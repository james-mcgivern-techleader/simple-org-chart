# Employee People Directory Design

## Intent

Add a read-only, employee-facing people directory that every authenticated application user can browse
without gaining access to the administrator People experience. The directory makes it easier to find a
colleague, understand what they do, and navigate their organisational context without requiring the user to
search the chart visually.

Profiles contain a useful set of standard fields, globally defined typed custom fields, an uploaded photo,
and position-derived relationships. All populated fields are visible in the employee directory by default.
Administrators decide which fields an employee may hide; employees may hide only those fields, and
administrators retain the complete values in the administrator People area. Mandatory identity and
structure are never hideable.

Success means an ordinary user can search all profile values they are permitted to see, open a shareable
person detail view, navigate there from an occupied dynamic-org-chart node, and never infer a hidden value
through API payloads, search behaviour, photos, caches, or other employee-facing browser responses.

## Problem and outcome

Today the primary People route is administrator-only even though ordinary users can view the org chart and
their own editable profile. Finding someone by expertise, location, working pattern, or another profile fact
is therefore impossible. The prescribed solution is a separate directory rather than broader read access to
the administrative user-management surface.

The desired outcome is that an authenticated user can quickly identify and understand the right colleague
while each employee retains the permitted privacy controls and administrators retain organisational
oversight. Initial product signals are successful directory searches, profile opens, org-chart-to-profile
navigations, and low rates of searches that return no useful result. Product analytics are not added by this
change; these signals require privacy-reviewed measurement before collection.

## Goals

- Add a **Directory** primary-navigation destination for every authenticated, fully onboarded application
  user.
- Present a searchable people-card collection and a responsive person-detail drawer/page.
- Show photo or initials avatar, full and preferred names, pronouns, role, team, location, time zone, phone,
  working pattern, responsibilities, skills, expertise, and profile links when populated and permitted.
- Show the manager chain, occupied direct reports, and occupied team peers from the position model.
- Add an explicit **View profile** action to selected occupied nodes in the dynamic org chart without
  changing the node-selection/focus interaction. Vacant nodes do not have a profile action.
- Give employees one place to edit their own non-structural profile values, upload/remove their photo, edit
  typed custom values, and manage permitted visibility choices.
- Let administrators define typed custom fields globally and decide which standard and custom fields users
  may hide.
- Keep mandatory identity and organisational structure visible: full name, job role, team, manager chain,
  occupied direct reports, and occupied team peers are never hideable.
- Give administrators a complete administrative person view, including values hidden from the employee
  directory and an indication of which values the employee hid.
- Enforce disclosure and search privacy on the server, never by sending a complete object and hiding fields
  in React.
- Preserve the existing position-owned structure, setup gate, server-side session, generated API-contract
  workflow, and single Spring Boot/PostgreSQL deployment.

## Non-goals and anti-goals

- Do not turn the administrator People page into the employee directory or expose administrative roles,
  onboarding state, row versions, or management actions in directory contracts.
- Do not turn core identity, authentication, or organisational structure into generic custom-field values.
- Do not let employees create per-profile field definitions; definitions are global and administrator-owned.
- Do not add arbitrary JSON, formulas, rich HTML, executable markup, person references, files, or nested
  custom values.
- Do not make optional enrichment fields part of first-login completion or block application access when
  they are empty.
- Do not add vacancies as directory people. Vacancies remain position/chart concepts.
- Do not silently broaden the MCP tool schemas or disclose new profile/custom fields to MCP clients.
- Do not extend CSV or portable organisation JSON import/export with enriched profile fields or photo bytes
  in this delivery. The existing export remains structural organisation interchange, not a complete profile
  backup; documentation must say so explicitly.
- Do not add a separate search service, object store, frontend server, global client store, or new deployable.
- Do not collect profile-view or search analytics until the event contents, retention, and access have had a
  separate privacy review.

## Confirmed product decisions

- All non-null standard and custom field values are visible in the employee directory by default.
- Custom-field definitions are global, not profile-specific.
- Administrators decide whether a field is user-hideable.
- Employees may hide a populated value only when its definition allows it.
- Full name and position-derived organisational relationships are never hideable.
- Administrators can see every stored value in the administrator People area even when the owner hid it
  from the employee directory.
- Employees edit their own non-structural standard/custom values and visibility; administrators may edit
  any person's values.
- Photos are uploaded from the edit-profile screen.
- The accepted primary layout is a people-card directory with a right-hand detail drawer on desktop and a
  full-width detail surface on narrow screens.
- The dynamic org chart exposes profile navigation as an explicit secondary action on a selected occupied
  node. It does not replace ordinary node selection.

## Constraints and existing boundaries

- `app_user` owns person/security facts and points to one occupied `org_position`; position owns required job
  role, optional team, and optional manager position. Relationships must continue to derive from this graph.
- `USER` already reads organisation/chart data. The existing `/api/users` GET contracts are currently
  reachable to ordinary users even though the frontend People page is hidden, and several chart/position
  responses include email, supplier, or roles. This change must close those disclosure paths rather than
  assuming the navigation guard is authorization.
- The MCP directory is a separate optional installation-client boundary with fixed people-shaped schemas
  and independent authentication. Its repository/query code is useful prior art, but browser directory DTOs,
  privacy policy, and authorization must not depend on MCP being enabled.
- The application targets at least 10,000 people and already verifies that scale for MCP. Directory search
  and person reads must remain bounded and indexed at that size.
- Browser transport types and Zod validators are generated from Spring OpenAPI. Handwritten frontend code
  consumes generated transport types and owns only presentation/domain projections.
- The application is unreleased and Flyway `V1` is a consolidated baseline. Adoption uses a fresh database
  and coordinated backend/frontend deployment; no compatibility migration or dual-write path is required.
- Existing organisation writes use `OrganisationWriteGuard`; effective no-ops preserve the organisation
  revision.

## Approaches considered

### Selected: relational standard profile plus typed custom values and a dedicated directory boundary

Keep core profile concepts explicit, store global custom definitions and typed values relationally, and add
browser-directory-specific controllers, services, repositories, and DTOs. System and custom fields share a
policy registry for presentation order and hideability, but system values remain strongly typed domain
fields. Directory queries return a privacy-filtered projection; administrator queries return a complete
projection.

This preserves the user/position domain, supports indexed search and database constraints, keeps the
disclosure boundary testable, and avoids coupling ordinary directory reads to administrative models.

### JSONB profile document

Store optional standard/custom values and hidden keys in one JSONB document per person. This would make
field addition quick, but it moves validation and compatibility into application code, makes type-safe
queries and constraints weaker, complicates global search/indexing, and makes obsolete values harder to
reason about. Rejected.

### Fully generic field/value engine

Represent almost every profile value through field metadata and EAV rows. This provides a superficially
uniform renderer, but core concepts become indirect key lookups and mandatory position/identity invariants
still need dedicated handling. API contracts, imports, validation, and integration code become harder to
understand. Rejected.

## Domain and persistence design

### Standard profile facts

Add a one-to-one `person_profile` aggregate keyed by `app_user.id` for optional, employee-editable facts:

- preferred name;
- pronouns;
- location;
- IANA time-zone identifier;
- phone;
- working pattern; and
- responsibilities.

Keep full name, email, supplier identity, roles, onboarding state, and occupied position in their existing
owners. Skills, expertise, and links are ordered child collections of `person_profile` rather than delimited
strings:

- skills and expertise are trimmed plain-text tags with case-insensitive duplicate prevention per profile;
- a link has a stable ID, type (`SLACK`, `TEAMS`, `LINKEDIN`, `INTERNAL`, or `OTHER`), display label, HTTPS
  URL, and display order; and
- responsibilities and all other prose are plain text, not Markdown or HTML.

Preferred name is used as the friendly display name when visible and populated, while full name remains
visible in the detail view and searchable. Hiding preferred name falls back to full name everywhere.

The standard fields are optional and do not change onboarding. The existing profile rules continue to own
full name and the user's position changes; this feature does not move manager/team/job-role writes into the
custom-field subsystem.

### Global field definitions

Create a `profile_field_definition` registry containing both immutable system definitions and
administrator-created custom definitions. A definition has:

- server-generated UUID and immutable stable key;
- origin (`SYSTEM` or `CUSTOM`);
- either a code-owned system presentation shape or a custom value type, according to its origin;
- label and optional help text;
- display section and display order;
- active state;
- `user_hideable`; and
- flags that say whether the type, key, hideability, or deletion is system-locked.

System presentation shapes include scalar text, photo, tag list, link list, structural reference, and
structural collection. They tell the server/frontend how to obtain and render a code-owned system value;
they are not offered as administrator-selectable custom types. Custom definitions instead have one of the
closed custom value types below. Database checks require exactly the metadata appropriate to the origin.

Seed definitions with an explicit initial privacy matrix:

- full name, job role, team, manager chain, direct reports, and team peers are locked non-hideable; and
- preferred name, pronouns, email, supplier name, photo, location, time zone, phone, working pattern,
  responsibilities, skills, expertise, and links start user-hideable and may be made non-hideable by an
  administrator.

Hideability never hides a value by itself: every populated optional field remains visible until its owner
creates an override. Email and supplier name are ordinary directory fields under this policy and appear in
detail/search when populated and not hidden. A custom definition starts active and optional; its creation
form requires the administrator to choose hideability and defaults that choice to user-hideable. Custom
fields are never required during onboarding in this version.

Supported custom value types are deliberately closed:

- short text (up to 200 Unicode code points);
- long text (up to 2,000 code points);
- decimal number;
- boolean;
- calendar date;
- URL (HTTPS only);
- email;
- phone;
- single select; and
- multi-select.

Phone values are trimmed display strings of at most 50 code points. Validation permits an optional leading
`+`, digits, ordinary dialling punctuation/spacing, and one extension marker, requires between 3 and 30
digits in total, and does not claim that the number is reachable or valid for a country. Store the display
value plus a derived digits-only search form; do not add a phone-validation dependency in this delivery.

Decimal values use PostgreSQL `NUMERIC(30,10)` and Java `BigDecimal`. The JSON/OpenAPI wire value is a
canonical plain decimal string, not a binary floating-point JSON number, so generated JavaScript clients do
not lose precision. Validation rejects excess precision/scale and exponent notation; search uses the same
canonical plain form.

The installation may define at most 100 active custom fields, with at most 100 active options per select and
50 selections for one multi-select value. These bounds protect profile payloads, forms, and search indexes.
There is no arbitrary JSON escape hatch.

Definition keys never change. A definition's type becomes immutable as soon as it is created; a different
type requires a new definition. Labels, help text, ordering, active state, and permitted hideability remain
editable. Active labels must be unique case-insensitively. An unused custom definition may be deleted; one
with values or privacy overrides is deactivated instead. An option in use is also deactivated rather than
deleted. Inactive values remain visible to administrators as archived data but are absent from employee
directory, employee edit, and search projections.

Deactivating a selected option preserves the stored selection for administrative history. A single-select
value using an inactive option has no employee-visible value; a multi-select exposes only its active selected
options. Employee saves preserve inactive selections they were not allowed to see, except that choosing a
new active single-select option replaces the archived single selection. Administrators may remove archived
selections explicitly. If deactivation leaves no active employee-visible value, remove that field's privacy
override in the same transaction; reactivation therefore republishes the old selection as visible by
default. If a multi-select still had active choices and retained a field-level hidden override, a reactivated
choice remains hidden with the rest of the field. The administrator confirmation explains these effects.

### Typed custom values

Store custom values separately from standard profile columns. `person_custom_field_value` identifies the
person, custom definition, and custom value type and has type-specific scalar columns. A composite foreign
key to `profile_field_definition(id, custom_value_type)` prevents a row from claiming a different type or
referencing a system definition, and a database check permits exactly the column appropriate to that type.
Select options use definition-owned option IDs; multi-select choices use a child selection table with
uniqueness constraints.

The service validates definition activity, value type, size, URL scheme, email, phone, select-option
ownership, and per-field cardinality before persistence. A null/empty value is represented by no value row.
Clearing a value also deletes its privacy override so repopulating it later returns to the visible-by-default
rule.

### Privacy overrides

`person_field_visibility` has a unique `(person_id, field_definition_id)` pair and represents only the
exception `HIDDEN_FROM_DIRECTORY`. No row means visible. The service accepts an override only when:

- the field is active and populated for that person;
- the definition is user-hideable; and
- the caller is the profile owner or an administrator acting through the administrative command.

When an administrator changes a definition from hideable to non-hideable, the same transaction removes all
overrides for that definition, rebuilds the affected employee-search documents, and makes the populated
values visible. The administrator UI must warn about this consequence. Turning hideability on later does
not resurrect old overrides.

The employee directory applies the same redaction to every viewer, including the profile owner and an
administrator using the Directory route. Owners edit and inspect hidden values in **Your profile**;
administrators inspect them in **People**. This makes the Directory a faithful preview of what employees can
see and keeps only two disclosure modes: directory-filtered and administrative-complete.

### Photos

Store one processed avatar record per person in PostgreSQL, separate from ordinary profile rows. PostgreSQL
is selected because this is a single deployable with no existing object-store dependency, photo access is
authorization-sensitive, and bounded processed avatars at the 10,000-person target are operationally
reasonable.

Accept JPEG and PNG uploads only. Bound request bytes, decoded dimensions, and total pixels before allocating
large images. Decode and re-encode the upload to remove metadata and reject malformed, animated, or
polyglot content. Store only the processed image, media type, byte length, digest/ETag, dimensions, and
updated timestamp; do not retain the original. The concrete processed size and byte ceiling are builder
choices, provided they keep a useful avatar and prove the 10,000-person storage bound.

Photo is a standard field subject to its global hideability policy. A hidden or absent photo produces the
initials avatar. The authenticated photo endpoint rechecks directory visibility on every request, returns
404 for unavailable/hidden photos, sets `X-Content-Type-Options: nosniff`, and uses private revalidation with
an ETag rather than public immutable caching. Upload and deletion are CSRF-protected mutations.

### Population and relationships

The directory contains all positioned people, including employees, suppliers/contractors, and positioned
`PROFILE_PENDING` users. A positionless `PROVISIONED` identity is excluded until it occupies a position;
administrators still see it in People. This matches the dynamic chart and guarantees every occupied chart
node with a person has a valid directory target.

Relationships are calculated from current positions:

- the manager chain contains occupied manager positions from the immediate manager upward and stops at a
  root or a vacant manager position; it never skips a vacancy to imply a different manager;
- direct reports are occupants of immediate child positions, excluding vacant child positions; and
- team peers are other occupants of the same team, excluding the selected person.

Relationship collections are bounded and paginated where they can exceed an ordinary detail payload. The
detail response includes counts and a small initial set; separate endpoints return additional direct reports
or peers. The manager chain is bounded at 1,000 entries and fails safely on a cycle or inconsistent graph.

## Disclosure boundaries and authorization

### Employee directory

Add directory-specific read controllers under `/api/directory`. `USER` may browse/search positioned people,
read a permitted person detail, read relationship summaries, and retrieve a permitted photo after setup is
complete. Directory DTOs never contain application roles, onboarding state, row versions, field privacy
records, hidden-field keys, or null placeholders that distinguish hidden from unavailable data.

Standard header and structural fields are explicit in directory DTOs. Visible custom values use a typed
`DirectoryFieldValue` union containing definition ID/key, label, type, and the matching typed value. Hidden
and inactive fields are omitted, not returned as `null` or `hidden: true`.

### Self-service profile

Extend `/api/profile` with complete standard/custom values, field definitions applicable to self-editing,
current visibility choices, and photo-management state. The owner sees hidden values here. Profile writes
validate all values and visibility together and require the version/ETag last read so two tabs cannot
silently overwrite each other. A stale write receives a stable conflict response and preserves the draft in
the browser.

### Administrator People

Make all `/api/users` list/detail/search reads explicitly `ADMIN` once equivalent ordinary-user reads have
moved to Directory or a narrower structural picker. Add an administrator profile-detail/edit contract that
contains every active and archived value plus `hiddenFromDirectory` for applicable fields. Roles and
onboarding state remain administrative only.

Definition/option management is `ADMIN` only. The existing administrator-retention, CSRF, setup, position,
and organisation-revision rules continue to apply.

### Other browser surfaces

Privacy is not complete if another ordinary-user response returns a hidden value. Inventory every
employee-readable person projection, especially org chart, position options, user search, accessible chart
text, and image rendering.

- Org-chart occupants retain stable person ID and mandatory full name; team and job role remain structural.
  Application roles are removed. Optional email/supplier presentation may remain only when projected through
  the same field policy; otherwise it is omitted. The explicit profile action carries only the person ID.
- Ordinary-user manager/position pickers receive only the structural identity needed for selection. They do
  not inherit administrator `UserResponse` or email merely because the existing endpoint contains it.
- Administrator editing initiated from the chart fetches the complete administrator record after
  authorization rather than embedding it in the chart response.
- Static/Graphviz chart output must follow the same employee disclosure contract as the dynamic chart.

Add non-disclosure regression tests that fail if roles or hidden values appear through any employee-readable
browser endpoint.

### MCP and import/export boundaries

MCP remains the independently authenticated installation-wide read integration described by ADR-0009 and
ADR-0010. This delivery adds no new MCP fields and does not reinterpret MCP as an employee browser session.
Employee directory privacy choices therefore do not change its existing fixed schemas. The profile UI must
describe its controls as hiding values from the **employee directory**, not from administrators, exports, or
installation integrations. A future requirement for integration-wide privacy would supersede the MCP
disclosure decision and requires its own contract migration.

Administrative import/export may read current core person data as it does today, but enriched fields,
definitions, visibility records, and photo bytes are not added to its portable formats in this delivery.

## Search design

The directory has one global search box rather than a field selector. With no query it pages positioned
people alphabetically. With a query it searches every visible value owned by that person:

- full/preferred name, pronouns, email, supplier, location, time zone, phone, working pattern,
  responsibilities, skills, expertise, and link labels/URLs when visible;
- job role, team, and immediate manager name, which are mandatory structural facts; and
- every active visible custom value, using option labels for selects and canonical text forms for other
  types.

Derived relationship collections such as peer names and direct-report names are navigation, not the
person's own profile fields, and are not search terms. Otherwise one colleague's value would cause unrelated
people to match transitively.

Maintain a bounded `directory_person_search` projection per person with two indexed documents:

- `directory_document`, containing mandatory and currently visible values; and
- `admin_document`, containing all active values.

Use PostgreSQL's `simple` full-text configuration plus deterministic prefix handling suitable for names,
emails, URLs, phone fragments, tags, and ordinary prose. Exact SQL/index choices are left to the builder but
must not scan every EAV row for every request. Search-document updates are synchronous with the value,
visibility, structural, definition, or option change that affects them. Privacy-changing writes must not
commit while an old employee-search document can still match the hidden value. There is no eventually
consistent privacy window.

Employee directory endpoints always query `directory_document`; administrator People search queries
`admin_document`. Search matches, ranking, result counts, highlights, and snippets are derived from the same
document, so a hidden value cannot affect ordering or reveal its existence. Stable ordering uses relevance,
then folded display/full name, then person ID. Query length, result size, and page size are bounded.

At 10,000 people with 100 global custom definitions and representative populated values, a warm employee
search and a person-detail read should complete within 300 ms at p95 in the component performance profile.
The implementation must record representative `EXPLAIN (ANALYZE, BUFFERS)` evidence for the chosen indexes;
this is a design threshold, not permission to log user queries in production.

## Browser experience

### Directory route

Add `/directory` and `/directory/people/:personId`. Search query and page are URL state so results are
bookmarkable and back/forward navigation works. The stable person route opens the selected card's detail
drawer on desktop and a full-width detail surface on narrow screens. Closing the detail restores the search
URL; loading a person URL directly loads both the person and enough directory context to render safely.

Cards show photo/initials, preferred/full name, job role, team, and a small set of visible useful facts. The
drawer groups visible values into availability/contact, responsibilities, skills/expertise, custom fields,
organisation, and links. Empty/hidden sections are absent. External links are visibly labelled, open safely
with `noopener noreferrer`, and allow HTTPS only.

Manager, direct-report, and peer entries are directory-person links. The org-chart affordance links back to
the focused chart where useful. Relationship loading/failure is isolated from the core person detail so a
large or inconsistent relationship collection does not erase the person's permitted profile.

Search is debounced, aborts superseded requests, and never leaves an older response over a newer query.
Loading, empty, unavailable-person, malformed-response, and safe retry states follow existing frontend
patterns.

### Org-chart handoff

When an occupied node is selected, show an explicit **View profile** secondary action beside existing focus,
report-expansion, and administrator edit affordances. It calls client-side navigation to
`/directory/people/:personId` and stops graph-event propagation. A vacant node never renders this action.
Keyboard and accessible chart alternatives expose the same link.

### Edit profile and privacy

Expand **Your profile** into coherent sections without adding another global state library. Each populated
hideable field has a visible/hidden control beside it. Non-hideable fields show **Always visible** rather than
a disabled switch. Empty fields have no privacy control; adding a value makes it visible by default. Copy
states plainly that hiding applies to the employee directory and that administrators retain access.

Photo upload includes preview, replace, remove, progress, safe validation errors, and initials fallback.
Custom fields render from their definition type. A single save validates the editable standard/custom values
and privacy choices; photo is a separate upload command so a failed binary upload does not discard text
edits.

### Administrator field management

Link **Manage directory fields** from the administrator People page to `/directory-fields`; do not add
another crowded primary-navigation item. The page lists system and custom definitions, type, active state,
ordering, and user-hideability. System locks are explicit. Creating/editing a definition uses type-specific
option controls. Consequential changes such as making a field non-hideable or deactivating a populated field
require confirmation that describes the visibility effect without exposing values.

The administrator person detail/edit view shows all values, archived values, and which active values the
employee hid. It does not impersonate the directory view; administrators can open the ordinary Directory
route to see the employee-visible projection.

### Accessibility

- Treat the route-backed detail as navigational content, not an inaccessible visual-only drawer.
- Move focus to the person heading on open and restore it to the originating card on close when possible.
- Support Escape/back behaviour on the temporary narrow-screen drawer without trapping browser navigation.
- Make search results, privacy controls, upload errors, relationship counts, and loading changes available to
  assistive technology without noisy announcements.
- Preserve keyboard access to all org-chart actions and do not rely on colour, hover, or the photo to convey
  identity or privacy state.
- Verify automated accessibility checks plus keyboard and screen-reader journeys; automated checks alone are
  insufficient.

## Validation and invariants

- A field definition's key and type never change.
- A system lock cannot be relaxed through a request payload.
- A custom value always matches the current definition type and, for selects, an option owned by that
  definition.
- A hidden override cannot exist for a null, inactive, or non-hideable value.
- All populated active values without an override are employee-visible by default.
- Full name and structural relationships are always employee-visible.
- Directory projection and directory search use the same visibility decision.
- Administrative projection ignores directory hiding but identifies it.
- Directory/API responses do not disclose whether an omitted optional field is empty, inactive, or hidden.
- Profile links are safe HTTPS URLs; prose remains escaped plain text.
- Uploaded photos are decoded/re-encoded bounded raster images, never raw SVG, GIF, or an unverified original.
- The position graph remains the only source for manager, direct-report, and peer relationships.
- A positionless provisioned identity is not directory-addressable.
- Effective no-op writes preserve the organisation revision and search/photo digest.

## Error and concurrency behaviour

Use stable errors for invalid field definition, type mismatch, invalid option, field limit, field locked,
field not hideable, stale profile/definition, invalid photo, photo too large, unavailable person, and invalid
organisation structure. Messages are safe and do not echo profile values, upload bytes, raw URLs, or search
queries.

Profile and definition writes use optimistic versions/ETags in addition to the existing organisation write
guard. Stale saves fail as a whole; the frontend preserves the draft and offers reload/reconciliation rather
than silently overwriting another update. Multi-value and privacy changes commit atomically with the profile
write. Photo replacement commits independently and never leaves a partial blob record.

Logs may contain operation, outcome, safe error code, elapsed time, actor/subject UUID where existing policy
allows it, and aggregate counts. They must not contain search text, field values, link URLs, phone numbers,
photo bytes, filenames, or hidden-field labels/values. This version does not add per-view audit logging;
administrative viewing follows the existing People access model.

## API outline

Exact record names may follow local conventions, but the capabilities and disclosure split are fixed.

Employee reads:

- `GET /api/directory/people?query=&page=&size=` — visible summaries and safe match context;
- `GET /api/directory/people/{personId}` — visible detail plus relationship counts/initial entries;
- `GET /api/directory/people/{personId}/direct-reports` — bounded occupied people summaries;
- `GET /api/directory/people/{personId}/peers` — bounded occupied people summaries; and
- `GET /api/directory/people/{personId}/photo` — permitted processed photo.

Self service:

- `GET /api/profile` — existing structural values plus editable enrichment definitions/values, visibility,
  and profile ETag;
- `PUT /api/profile` — atomic standard/custom value and visibility replacement with `If-Match`;
- `PUT /api/profile/photo` — bounded multipart upload; and
- `DELETE /api/profile/photo` — remove own photo.

Administrator capabilities:

- existing `/api/users` list/detail/search/write contracts become explicitly administrator-only;
- an administrator profile detail/update capability returns all values and hidden markers;
- `/api/profile-field-definitions` provides administrator definition/option lifecycle; and
- administrator photo replace/remove commands operate through the administrator person boundary.

OpenAPI describes typed union shapes, enum values, nullability, limits, and errors. Directory/custom-field
frontend modules consume generated transport types and Zod parsers; the generated directory remains
machine-owned.

## Frontend ownership

Add a cohesive `frontend/app/features/directory/` feature owning directory API adapters, projections, search
hook, relationship loading, cards, detail surface, and tests. Route modules remain thin. Profile owns
self-editing and privacy state; users owns administrator person management; org-chart owns only the
navigation affordance and imports a narrow callback/link contract rather than directory state.

Transient query, selection, drawer, upload, and draft state stays at the narrowest feature owner. API calls
use `useSession().request`, generated contracts, abort signals, and safe failure results. Do not introduce
React Query, Redux, or a global custom-field form framework for this feature.

## Change safety and delivery slices

Deliver as reviewable vertical slices while preserving the final contract:

1. Establish global system field policies, standard profile persistence, privacy projection, and a minimal
   directory route using mandatory identity/structure plus one hideable field. Tighten existing ordinary
   browser person projections in the same slice so privacy has no known bypass.
2. Add the accepted directory detail layout, relationship endpoints, deep links, and dynamic/static org-chart
   **View profile** handoff.
3. Add self-service enrichment/privacy editing and safe photo upload/storage/serving.
4. Add administrator field-policy management and complete administrative person profiles.
5. Add typed custom definitions, options, values, rendering, privacy, and search across the supported type
   set.
6. Complete indexed search projection, 10,000-person performance evidence, accessibility/manual journeys,
   documentation, and full regression verification.

Each slice must keep authorization fail-closed and may be deployed only when it does not expose values before
their privacy controls exist. If partial deployment is necessary, keep the Directory navigation disabled
until slices 1–3 are together. Backend and frontend deploy together. Rollback uses the prior application and
a fresh database for that baseline, matching the repository's current unreleased migration policy.

## Testing and verification

### Domain and persistence

- Definition locks, immutable key/type, limits, option ownership, activation/deactivation, and delete rules.
- Type-specific values and database checks/composite foreign keys for every supported type.
- Visible-by-default behaviour, legal/illegal overrides, null-value cleanup, and hideable-to-locked policy
  transition.
- No-op revision behaviour, optimistic conflicts, and atomic multi-value/privacy updates.
- Photo byte/dimension/pixel limits, signature/media mismatch, corrupt/truncated/polyglot/animated inputs,
  metadata removal, replacement, deletion, and transactional failure.

### Authorization and non-disclosure

- Anonymous, setup-incomplete, ordinary-user, owner, and administrator matrices for every new endpoint.
- Hidden values absent from directory detail, cards, search corpus, match explanations, counts/ranking,
  dynamic/static chart, position/user pickers, errors, logs, photo URL/bytes, and cache behaviour.
- Administrator People returns complete values and hidden markers; ordinary Directory remains filtered even
  for an administrator.
- Roles/onboarding/authentication details never appear in directory or chart DTOs.
- Direct object access to excluded/positionless people and hidden photos fails without revealing why.

### Query and structural behaviour

- Search every permitted standard/custom type, punctuation/case/Unicode, prefix behaviour, deterministic
  pagination, empty query, bounded query, and stale-response prevention.
- Search-document updates are synchronous with hide, unhide, clear, option rename/deactivate, definition
  policy, team/job-role/manager, and profile changes.
- Manager chain stops at vacancies; reports/peers exclude vacancies and self; corrupt cycles/dangling
  references fail safely.
- 10,000-person representative data with maximum definitions verifies response limits, query plan/index use,
  p95 thresholds, and bounded relationship reads.

### Frontend and accessibility

- Directory loading, cards, search, empty/failure states, deep-linked drawer, back/close focus restoration,
  responsive detail, safe links, and relationship navigation.
- Profile type-specific editors, visible/hidden controls, **Always visible** locks, cleared-value behaviour,
  stale-save draft preservation, and photo journeys.
- Administrator definition lifecycle, consequence confirmations, system locks, archived values, and full
  visibility.
- Org-chart profile action appears only for occupied selected nodes, stops propagation, and has equivalent
  keyboard/accessible-tree behaviour.
- Automated accessibility plus keyboard and screen-reader review of directory, detail, privacy, upload, and
  field-management journeys.

Run focused tests first, then the generated-contract checks, frontend lint/type-check/component tests,
Spring component/security tests, packaged build, full `./mvnw test`, and `git diff --check`. Report the exact
verification performed and retain no real employee data in fixtures or captured logs.

## Discovery assumptions and evidence

The accepted mockup establishes stakeholder direction, not end-user evidence. Before or during the first
delivery slice, the product trio should test the highest-risk assumptions:

| Assumption | Risk | Existing evidence | Uncertainty | Consequence if wrong |
| --- | --- | --- | --- | --- |
| Employees can find a colleague faster with global search plus cards/drawer than with the chart alone. | Value/usability | Requested feature and accepted layout | Medium | Medium |
| People understand visible-by-default and the exact scope of “hidden from employee directory.” | Usability/viability | Policy agreed in design only | High | High |
| Administrators can configure hideability without accidentally exposing sensitive values. | Usability/viability | No user evidence | High | High |
| A synchronous PostgreSQL search projection meets privacy and 10,000-person latency needs. | Feasibility | Existing PostgreSQL/MCP scale evidence | Medium | High |
| Bounded database-stored processed avatars are operationally acceptable. | Feasibility/viability | Existing single-deployable constraint | Medium | Medium |

Use a task-based clickable-prototype session with representative employees and administrators to test search,
profile comprehension, hiding a phone number, and making a field non-hideable. Confidence increases when
participants correctly predict what another employee and an administrator can see without prompting.
Reconsider the copy or interaction if any participant believes a hidden value is removed from administrators
or integrations.

Run a technical spike with synthetic 10,000-person/maximum-field data to choose and prove the search index
and avatar bounds before locking the persistence implementation. Stop or redesign if privacy-changing writes
cannot update search atomically within an acceptable administrator action time or search misses common name,
skill, phone, email, and option-label cases.

## Residual risks and later decisions

- The visible-by-default policy is intentionally privacy-sensitive. UI copy and administrator policy review
  reduce misunderstanding but do not replace organisational/legal governance.
- Installation MCP clients and administrative export are separate privileged/integration boundaries; users
  hiding a field from the employee directory does not make it globally secret. This must be documented in
  product copy and operator guidance.
- Profile enrichment and photos are not portable through the existing organisation JSON/CSV formats in this
  delivery. A future backup/interchange design must address definitions, archived values, visibility,
  processed photos, size, and redaction explicitly.
- If avatar storage or traffic grows beyond the proven database bound, introduce object storage behind the
  same photo service/authorization contract rather than leaking storage URLs into profile DTOs.
- Field-level audit history, delegated profile editors, audience groups, manager-only fields, public/external
  directories, localisation, rich working-hours availability, and custom-field formulas/references are
  separate product decisions.

## Builder discretion

The builder may choose exact Java record/class names, repository query composition, component file split,
processed avatar dimensions/encoding within the stated safety/storage bounds, and PostgreSQL full-text/index
details after the required spike. Those choices must preserve the fixed disclosure modes, atomic privacy
updates, typed-value constraints, URL/deep-link behaviour, position-derived relationships, generated API
contracts, and accepted interface.
