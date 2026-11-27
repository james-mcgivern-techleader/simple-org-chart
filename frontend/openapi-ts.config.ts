import { defineConfig } from "@hey-api/openapi-ts";

export default defineConfig({
  input: "../openapi/browser-api.json",
  output: "app/api/generated",
  plugins: [
    "@hey-api/typescript",
    {
      name: "zod",
      // Zod 4 generation uses z.object(), accepting and stripping additive fields.
      compatibilityVersion: 4,
      definitions: { enabled: true, name: "z{{name}}", case: "camelCase" },
      requests: { enabled: true, name: "z{{name}}Data", case: "camelCase" },
      responses: { enabled: true, name: "z{{name}}Response", case: "camelCase" },
      $resolvers: {
        number(ctx) {
          if (ctx.schema.format !== "int64") return;

          // JSON counts stay numbers; the default int64 resolver coerces to bigint.
          // Reuse generator nodes so bounds still come from the OpenAPI schema.
          const numberContext = { ...ctx, schema: { ...ctx.schema, format: undefined } };
          const constant = ctx.nodes.const(numberContext);
          if (constant) return constant;
          numberContext.chain.current = ctx.nodes.base(numberContext);
          numberContext.chain.current = ctx.nodes.min(numberContext) ?? numberContext.chain.current;
          numberContext.chain.current = ctx.nodes.max(numberContext) ?? numberContext.chain.current;
          return numberContext.chain.current;
        },
      },
    },
  ],
});
