import { error, log } from "node:console";
import { readdirSync, readFileSync } from "node:fs";
import { dirname, isAbsolute, join, relative, resolve } from "node:path";
import process from "node:process";
import { fileURLToPath } from "node:url";

import ts from "typescript";

const frontendRoot = resolve(dirname(fileURLToPath(import.meta.url)), "..");

// Exact paths only: these boundaries belong to the browser, not the JSON API.
const browserOwnedBoundaries = new Set([
  "app/application-config.ts", // Executable window.__APP_CONFIG__ bootstrap.
  "app/features/users/health-filter.ts", // URL query filter.
  "app/features/user-import/import-navigation-state.ts", // Stored navigation.
  "app/features/import-workflow/pending-confirmation.ts", // Stored retry identity.
  "app/features/organisation-data/confirmation-result.ts", // Stored generated receipt projection.
  "app/features/organisation-data/browser-storage.ts", // Stored navigation and summary projection.
]);

function appPath(fileName) {
  const normalized = fileName.replaceAll("\\", "/");
  return isAbsolute(normalized)
    ? relative(frontendRoot, normalized).replaceAll("\\", "/")
    : normalized.replace(/^frontend\//, "");
}

function excluded(fileName) {
  const path = appPath(fileName);
  return (
    browserOwnedBoundaries.has(path) ||
    path.startsWith("app/api/generated/") ||
    path.startsWith("app/test/") ||
    /\.(test|spec)\.tsx?$/.test(path) ||
    path.endsWith(".d.ts")
  );
}

function identifierName(node) {
  return node && (ts.isIdentifier(node) || ts.isStringLiteral(node)) ? node.text : null;
}

function functionName(node) {
  let expression = node;
  while (isTransparentExpression(expression.parent)) expression = expression.parent;
  const binding = expression.parent;
  if (
    ts.isVariableDeclaration(binding) ||
    ts.isPropertyAssignment(binding) ||
    ts.isPropertyDeclaration(binding)
  ) {
    return identifierName(binding.name);
  }
  return identifierName(node.name);
}

function isTransparentExpression(node) {
  return (
    ts.isParenthesizedExpression(node) ||
    ts.isAsExpression(node) ||
    ts.isSatisfiesExpression(node) ||
    ts.isNonNullExpression(node) ||
    ts.isTypeAssertionExpression(node)
  );
}

function containsUnknown(type) {
  return (
    !!type &&
    (type.kind === ts.SyntaxKind.UnknownKeyword || !!ts.forEachChild(type, containsUnknown))
  );
}

function localTypeDeclarations(node, name) {
  for (let scope = node.parent; scope; scope = scope.parent) {
    const parameter = scope.typeParameters?.find((candidate) => candidate.name.text === name);
    if (parameter) return [parameter];
    const declarations = scope.statements?.filter(
      (statement) =>
        (ts.isTypeAliasDeclaration(statement) || ts.isInterfaceDeclaration(statement)) &&
        statement.name.text === name,
    );
    if (declarations?.length) return declarations;
  }
  return [];
}

function bindTypeArguments(declaration, typeArguments, bound, seen) {
  const instantiated = new Set(bound);
  for (const [index, parameter] of (declaration.typeParameters ?? []).entries()) {
    const supplied = typeArguments?.[index];
    const argument = supplied ?? parameter.default;
    if (!argument || containsOpaqueType(argument, supplied ? bound : instantiated, seen))
      return null;
    // Opacity is all this policy needs; retain declaration identity to respect shadowing.
    instantiated.add(parameter);
  }
  return instantiated;
}

function containsOpaqueType(type, bound = new Set(), seen = new Map()) {
  if (
    type.kind === ts.SyntaxKind.UnknownKeyword ||
    type.kind === ts.SyntaxKind.AnyKeyword ||
    type.kind === ts.SyntaxKind.ObjectKeyword
  )
    return true;
  // The same recursive type can be visited with different type-parameter bindings.
  const bindingKey = [...bound]
    .map((parameter) => parameter.pos)
    .sort((a, b) => a - b)
    .join(",");
  const contexts = seen.get(type) ?? new Set();
  if (contexts.has(bindingKey)) return false;
  contexts.add(bindingKey);
  seen.set(type, contexts);
  if (ts.isTypeReferenceNode(type) || ts.isExpressionWithTypeArguments(type)) {
    const name = identifierName(ts.isTypeReferenceNode(type) ? type.typeName : type.expression);
    // Qualified names cannot be resolved safely by this syntax-local policy.
    if (!name) return true;
    for (const declaration of localTypeDeclarations(type, name)) {
      if (ts.isTypeParameterDeclaration(declaration)) {
        if (
          !bound.has(declaration) &&
          (!declaration.constraint || containsOpaqueType(declaration.constraint, bound, seen))
        )
          return true;
        continue;
      }
      const instantiated = bindTypeArguments(declaration, type.typeArguments, bound, seen);
      if (instantiated === null) return true;
      if (
        ts.isTypeAliasDeclaration(declaration) &&
        containsOpaqueType(declaration.type, instantiated, seen)
      )
        return true;
      if (
        ts.isInterfaceDeclaration(declaration) &&
        (declaration.members.some((member) => containsOpaqueType(member, instantiated, seen)) ||
          declaration.heritageClauses?.some((heritage) =>
            containsOpaqueType(heritage, instantiated, seen),
          ))
      )
        return true;
    }
  }
  return !!ts.forEachChild(type, (child) => containsOpaqueType(child, bound, seen));
}

function isTypedProjection(node, name) {
  return (
    name &&
    /^project[A-Z]/.test(name) &&
    node.parameters.length > 0 &&
    node.parameters.every((parameter) => parameter.type && !containsOpaqueType(parameter.type))
  );
}

function isExactKeyHelper(name) {
  return name === "exactKeys" || name === "hasExactKeys";
}

function unparenthesized(node) {
  return ts.isParenthesizedExpression(node) ? unparenthesized(node.expression) : node;
}

function isObjectKeyCount(node) {
  node = unparenthesized(node);
  if (!ts.isPropertyAccessExpression(node) || node.name.text !== "length") return false;
  const call = unparenthesized(node.expression);
  if (!ts.isCallExpression(call) || !ts.isPropertyAccessExpression(call.expression)) return false;
  return (
    ts.isIdentifier(call.expression.expression) &&
    call.expression.expression.text === "Object" &&
    call.expression.name.text === "keys"
  );
}

const comparisons = new Set([
  ts.SyntaxKind.EqualsEqualsToken,
  ts.SyntaxKind.EqualsEqualsEqualsToken,
  ts.SyntaxKind.ExclamationEqualsToken,
  ts.SyntaxKind.ExclamationEqualsEqualsToken,
  ts.SyntaxKind.LessThanToken,
  ts.SyntaxKind.LessThanEqualsToken,
  ts.SyntaxKind.GreaterThanToken,
  ts.SyntaxKind.GreaterThanEqualsToken,
]);

/**
 * Narrow policy check, not a replacement for reviewing boundary ownership.
 * Presentation projections consume generated types rather than decoding unknown bodies.
 * @param {string} sourceText
 * @param {string} fileName
 * @returns {import("./check-api-contract-boundaries.mjs").BoundaryViolation[]}
 */
export function findManualApiDecoders(sourceText, fileName) {
  if (excluded(fileName)) return [];
  const source = ts.createSourceFile(fileName, sourceText, ts.ScriptTarget.Latest, true);
  const violations = [];
  function report(node, construct) {
    violations.push({
      fileName,
      line: source.getLineAndCharacterOfPosition(node.getStart(source)).line + 1,
      construct,
    });
  }
  function visit(node, inTypedProjection = false) {
    if (
      ts.isFunctionDeclaration(node) ||
      ts.isFunctionExpression(node) ||
      ts.isArrowFunction(node) ||
      ts.isMethodDeclaration(node)
    ) {
      const name = functionName(node);
      if (isExactKeyHelper(name)) {
        report(node, `exact-key helper ${name}`);
        return;
      }
      if (
        name &&
        /^decode(?:[A-Z]|$)/.test(name) &&
        node.parameters.some((parameter) => containsUnknown(parameter.type))
      ) {
        report(node, `decoder ${name}`);
        return;
      }
      // Scope only the projection's own invariants; nested functions are checked independently.
      inTypedProjection = isTypedProjection(node, name);
    }
    if (ts.isCallExpression(node)) {
      const name = identifierName(
        ts.isPropertyAccessExpression(node.expression) ? node.expression.name : node.expression,
      );
      if (isExactKeyHelper(name)) {
        report(node, `exact-key helper ${name}`);
        return;
      }
    }
    if (
      !inTypedProjection &&
      ts.isBinaryExpression(node) &&
      comparisons.has(node.operatorToken.kind) &&
      (isObjectKeyCount(node.left) || isObjectKeyCount(node.right))
    ) {
      report(node, "exact-key comparison");
      return;
    }
    ts.forEachChild(node, (child) => visit(child, inTypedProjection));
  }
  visit(source);
  return violations;
}

function scan(directory, frontendRoot) {
  return readdirSync(directory, { withFileTypes: true })
    .sort((a, b) => a.name.localeCompare(b.name))
    .flatMap((entry) => {
      const path = join(directory, entry.name);
      const fileName = relative(frontendRoot, path).replaceAll("\\", "/");
      if (excluded(fileName) || fileName === "app/api/generated" || fileName === "app/test")
        return [];
      if (entry.isDirectory()) return scan(path, frontendRoot);
      return entry.isFile() && /\.tsx?$/.test(entry.name)
        ? findManualApiDecoders(readFileSync(path, "utf8"), fileName)
        : [];
    });
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const violations = scan(join(frontendRoot, "app"), frontendRoot);
  for (const violation of violations) {
    error(
      `${violation.fileName}:${violation.line}: forbidden ${violation.construct}; use a generated API schema.`,
    );
  }
  if (violations.length > 0) process.exitCode = 1;
  else log("Browser API contract boundaries are clean.");
}
