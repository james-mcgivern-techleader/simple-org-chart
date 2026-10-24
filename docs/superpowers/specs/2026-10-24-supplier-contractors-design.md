# Supplier Contractors Design

## Intent

Represent contractors as ordinary users with an optional supplier affiliation. Administrators and users editing their own profiles can maintain that affiliation; the Manage Users table can find and order users by supplier; and the org chart makes contractors recognisable at every zoom level while revealing their supplier with the other detailed information.

Success means `supplierName` is stored as part of the user, blank input never creates a contractor accidentally, and every user-facing representation stays consistent with the domain rule that a user is a contractor if and only if their supplier name is non-null.

## Goals

- Add nullable `supplierName: String` to the `User` entity and persist it in `app_user`.
- Add `User.isContractor(): boolean`, returning exactly `supplierName != null`.
- Trim leading and trailing whitespace from nonblank supplier names and convert blank or whitespace-only input to `null`.
- Limit supplier names to 200 characters after normalization.
- Apply normalization in both frontend submission paths and at the API boundary, with the domain model preserving the same invariant as a final safeguard.
- Include `supplierName` in the ordinary user/profile API representation and the org-chart API representation.
- Allow administrators to set or clear the supplier name in the Create user and Edit user dialog.
- Allow a user to set or clear their own supplier name on Your profile.
- Add a Supplier column to Manage Users and make it searchable and sortable.
- Mark contractors as `◆ Full Name ◆` anywhere the org-chart card shows the full name.
- Show the unlabelled supplier name right-aligned on the fourth line of a detailed org-chart card.
- Keep the existing report control on a separate fifth line.

## Non-goals

- Persisting a separate contractor Boolean or returning a redundant `isContractor` property in API JSON.
- Introducing a supplier entity, supplier catalogue, autocomplete, or supplier administration.
- Adding supplier information to user-search or manager-picker results.
- Filtering the Manage Users table across all columns at once; its existing single selected search field remains.
- Changing who may edit other user fields or changing profile/admin authorization.
- Adding contractor-specific behaviour beyond display, persistence, and `User.isContractor()`.

## Constraints and agreed choices

- `supplierName` is the sole source of truth for contractor status.
- The persisted column is nullable `VARCHAR(200)`.
- A value is normalized by trimming it; an empty result becomes `null`.
- Both admin and self-service profile forms expose the field.
- The Manage Users Supplier column participates in the existing field selector, substring search, and table sorting.
- Missing supplier values display as an em dash and sort after populated supplier values in both directions, matching Team and Job role.
- The org-chart supplier text has no `Supplier:` prefix.
- The contractor marker is the plain diamond glyph `◆` before and after the displayed full name. Because it is a text glyph rather than a coloured emoji, it inherits the card's calculated contrast colour.
- The visual org chart retains fixed node dimensions; all cards become tall enough for the five-line detailed layout so the compact and detailed states do not trigger relayout.
- Existing unrelated modifications in `frontend/app/components/app-shell.tsx`, `frontend/app/components/app-shell.test.tsx`, and `frontend/app/routes/home.test.tsx` are user work and must not be overwritten or included in this feature's commits.

## Approaches considered

### Direct user-field extension — selected

Add a nullable string to the existing entity and thread it through the established user, profile, table, and org-chart vertical slices. Derive contractor status rather than storing it.

This matches the requested model, keeps one source of truth, and follows the codebase's existing architecture without introducing new domain relationships.

### Dedicated `SupplierName` value object

A value object similar to `EmailAddress` could encapsulate normalization and validation. It was rejected because the requested model explicitly calls for a nullable string and the converter/serialization machinery would be disproportionate for one optional display value.

### Separate contractor flag or supplier relationship

A persisted Boolean or related supplier entity could support future supplier metadata. It was rejected because it would either create two values that can disagree or add unused schema and UI complexity.

## Design

### Persistence and domain model

Update the existing base schema in `V1__create_users.sql` so the `app_user` definition includes:

```sql
supplier_name VARCHAR(200),
```

Do not add a new Flyway migration. This project treats the base migration as mutable during development; applying the change locally requires dropping and recreating the development database, after which the development-data seeder repopulates it.

`User` gains a nullable `supplierName` field mapped to `supplier_name`, a getter, and `isContractor()`. Creation, admin replacement, and profile replacement all accept the field. Each mutation stores the normalized value so internal callers cannot create an empty-string contractor even if they bypass an HTTP request.

The normalization contract is:

- `null` becomes `null`;
- trim leading and trailing characters from the explicit ECMAScript whitespace set: U+0009–U+000D, U+0020, U+00A0, U+1680, U+2000–U+200A, U+2028, U+2029, U+202F, U+205F, U+3000, and U+FEFF; preserve internal whitespace and characters outside that set;
- an empty trimmed value becomes `null`;
- a non-empty value longer than 200 UTF-16 code units is rejected rather than truncated, consistently with Java and JavaScript string lengths.

The Java and TypeScript implementations pin that same character set explicitly so normalization cannot drift with platform whitespace definitions. The frontend applies the same length check before sending a request; its existing save-failure handling reports invalid input. API request normalization and domain checks remain authoritative safeguards for direct API and internal callers.

OIDC-created users and existing call sites that have no supplier create users with `null`. Development seed data may give one user a supplier so the feature is visible locally, but this must not change seeder idempotency or counts.

### API contracts

`UserRequest` and `UserProfileRequest` each accept nullable `supplierName` with a 200-character maximum after normalization. Their JSON construction/API-boundary logic normalizes the raw input before Bean Validation and command creation, ensuring arbitrarily long whitespace-only values become `null` while overlong meaningful values receive the existing validation error response.

`UserCommand` and `UserProfileCommand` carry the normalized nullable value to their services. The admin create/replace path and self-service profile update path both pass it into the corresponding entity mutation.

`UserResponse` includes `supplierName`, so `/api/users`, individual user responses, and `/api/profile` use the same complete user representation. `OrgChartResponse` also includes `supplierName` on every node. The API does not expose a redundant contractor Boolean; clients derive contractor presentation from the decoded nullable supplier value, while backend code uses `User.isContractor()`.

User search responses remain unchanged because neither the manager picker nor org-chart user search displays or filters by supplier.

### Frontend normalization and editing

The users and profile feature models add `supplierName: string | null`, and their runtime decoders require that field to be either a string or `null`. Inputs and drafts carry the same type.

Create user, Edit user, and Your profile each add an optional `Supplier name` text field with a 200-character HTML input limit. The field displays `""` while the model value is `null`. Immediately before serializing either admin or profile requests, the frontend trims the value and sends `null` when the result is empty. This duplicates the API rule intentionally for responsive, predictable requests; the API remains authoritative.

Successful responses replace local state as they do today, so the server-normalized value becomes the displayed value after save.

### Manage Users table

Add `supplierName` to `SortField`/`SearchField` and add a `Supplier` table heading and search-field radio option. The value accessor returns the supplier name or an empty string for missing values. Filtering remains case-insensitive substring matching.

Sorting uses the existing locale-aware collator. As with Team and Job role, missing supplier values are always placed after populated values, whether the populated values are sorted ascending or descending. Rows render an em dash for `null` and the normalized supplier name otherwise.

### Org-chart data and visual model

The org-chart decoder requires `supplierName` to be a string or `null` on every node and carries it through `UserTreeNode` and the flattened employee node data. A contractor is derived with `supplierName !== null`.

The custom Canvas node builds its name text as `◆ ${fullName} ◆` for a contractor and leaves employee names unchanged. The marker is present in compact and detailed states because the name is always visible. For contractors, truncate the inner full name to the available width before adding the markers so both diamonds remain present; ordinary employee names keep the existing truncation behaviour.

Detailed cards use a fixed five-line layout:

1. decorated or ordinary full name, left-aligned;
2. job role when present, left-aligned;
3. email, left-aligned;
4. supplier name when present, right-aligned against the card's inner right edge, with no prefix;
5. the existing Show/Hide reports affordance for managers, left-aligned.

The node height and vertical positions increase together, and the compact-box layout continues to use the exported node-height constant. Non-contractors reserve the same geometry but omit the supplier shape; non-managers omit the report affordance. Supplier text uses the existing maximum-length truncation and contrast colour.

The visually hidden accessible hierarchy adds contractor and supplier meaning in words rather than relying on the decorative diamond alone. Contractor entries identify the user as a contractor and include the supplier name alongside their existing role and email; employee entries remain unchanged.

## Testing

Backend domain and repository tests cover normalization, the 200-character boundary, persistence of a non-null supplier, clearing to `null`, and `isContractor()` for both states. Request/controller tests cover admin and profile create/update JSON, response serialization, blank normalization, trimming, and rejection of overlong meaningful values. Component/API tests verify the base-schema-backed value round-trips through admin, profile, and org-chart endpoints.

Frontend user/profile model and API tests cover strict nullable decoding and normalized request bodies. Dialog and profile-page tests cover initializing, editing, clearing, length limits, and successful server-normalized updates. Manage Users tests cover rendering, field selection, case-insensitive supplier search, ascending/descending sort, and missing values last.

Org-chart API/model tests cover nullable supplier decoding and propagation into flattened node data. Canvas-node tests cover diamonds in compact and detailed contractor names, undecorated employee names, right-aligned supplier details, truncation, and the separate fifth-line report affordance. Page tests cover supplier wording in the hidden accessible hierarchy.

Final verification runs Maven tests, frontend lint, frontend type checking, frontend unit tests, and the production frontend build.

## Risks and mitigations

- **Whitespace produces false contractors:** normalize independently in both frontend request serialization and API construction, then preserve the invariant in `User`.
- **Redundant status drifts:** do not persist or serialize a separate contractor flag; derive it solely from the nullable supplier.
- **Card content overlaps:** increase the fixed card height and give supplier and report controls separate lines; truncate both names and supplier text within the card width.
- **Diamond changes text width:** decorate before applying the existing truncation rule and test long contractor names.
- **Older or malformed API payloads silently lose the field:** runtime decoders require the nullable field, causing the existing error state instead of accepting an incomplete contract.
- **Self-service updates accidentally clear supplier:** include the decoded supplier in the profile draft and every profile PUT, and verify unchanged saves preserve it.

## Rollback

Before this base-schema change is deployed to any persistent environment, rollback consists of reverting the application and `V1__create_users.sql`, then recreating and reseeding the development database. Once a persistent environment has been created from the revised base schema, removing the column requires an explicit destructive schema change rather than editing an already-applied schema silently.
