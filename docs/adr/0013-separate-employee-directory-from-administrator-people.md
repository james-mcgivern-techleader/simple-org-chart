# ADR-0013 - Separate the employee directory from administrator People

  * Date: 2026-11-30
  * Status: ACCEPTED
  * Decision owner: James
  * Contributors: Codex (product discovery, architecture advice, implementation planning, implementation, and drafting)

## Decision

Provide two deliberately different browser projections of people.

The employee **Directory** is read-only and available to every authenticated user. It returns only
fields permitted by the current global policy and the person's visibility choices. It owns a
separate, scope-safe search projection, route-backed person detail, bounded relationship previews,
and privacy-filtered photo reads. The administrator **People** surface remains the complete account
and profile view, including roles, onboarding, stored hidden values, archived values, and profile
policy management.

Define standard and typed custom fields globally. A populated value is Directory-visible by
default. Administrators decide whether a field is user-hideable; locked fields cannot be hidden.
Users may hide only populated, hideable values. Enforce this policy on the server before building
Directory DTOs, search documents, relationship facts, accessible text, or photo responses. Do not
use client-side omission as a privacy boundary.

Maintain independently materialized employee and administrator search documents and update all
affected documents synchronously in the same transaction as profile, policy, option, structural,
import, or visibility changes. Store processed photos separately from profile JSON and expose them
through scope-specific, ETag-capable endpoints with non-public cache policy.

Keep browser profile enrichment outside the organisation CSV/JSON and MCP schemas. Those interfaces
do not gain custom definitions, profile values, visibility overrides, or photo bytes merely because
the browser has a richer directory.

## Context

The existing People area is an administrator workflow. Making it employee-readable would expose
roles, onboarding state, complete stored values, and management controls, while duplicating or
client-filtering it would create an unsafe privacy boundary. Ordinary users nevertheless need a
searchable way to find colleagues, understand responsibilities and expertise, and navigate manager,
report, peer, and chart relationships.

Profile attributes will continue to evolve. Hard-coding each new attribute across persistence,
search, API, and forms would make privacy behavior inconsistent and expensive to extend. At the same
time, per-person field definitions would prevent coherent policy, ordering, typed validation, and
index refresh.

## Options considered

### Option 1 (SELECTED): Separate disclosure-scoped Directory and complete administrator People

Build server-owned employee and administrator projections over one typed profile source of truth.

#### Consequences

  * Adopted because: an employee response cannot accidentally inherit account, role, onboarding, or
    archived data from an administrator DTO.
  * Adopted because: the search index contains only values permitted for its exact disclosure scope,
    so hidden values cannot leak through matches or snippets.
  * Adopted because: global typed definitions provide one place for limits, option lifecycle,
    ordering, hideability, and future attributes.
  * Adopted with: optimistic ETags for profile and policy writes; privacy and index updates occur in
    one transaction.
  * Adopted with: separate photo resources, safe processing, bounded relationship pages, and uniform
    unavailable responses to resist enumeration.
  * Adopted despite: two projections and their contract tests add implementation and operational
    complexity.
  * Adopted despite: browser visibility does not automatically apply to MCP or exports; each
    integration must state and test its own disclosure contract.

### Option 2: Make administrator People read-only for ordinary users

#### Consequences

  * Rejected because: the response contains complete and administrative facts that cannot safely be
    hidden by rendering logic.
  * Rejected because: management pagination, search, and edit contracts are shaped for administrators,
    not colleague discovery.

### Option 3: Keep the org chart as the only employee people view

#### Consequences

  * Rejected because: chart structure is not an effective search, expertise, contact, or accessible
    person-detail experience.
  * Rejected because: a person may need discovery through permitted profile facts rather than their
    reporting position.

### Option 4: Store arbitrary per-person JSON fields and filter them in the client

#### Consequences

  * Rejected because: it lacks global type, option, limit, ordering, and hideability policy.
  * Rejected because: client filtering cannot protect APIs, search, photos, accessible text, logs, or
    future consumers.

## Operational consequences

The feature is adopted through the consolidated fresh-database baseline. Operators must deploy the
backend and embedded frontend together and recreate unreleased installations rather than backfill or
repair Flyway checksums. Search acceptance uses a controlled synthetic 10,000-person profile with
scope-specific index plans and a warm p95 below 300 ms. It is an explicit opt-in release gate rather
than part of the ordinary hardware-independent test suite; the exact guarded command, photo limits,
and the 10,000-person storage budget are documented in the root README.

Manual screen-reader acceptance remains an explicit release activity; automated DOM, focus,
announcement, keyboard, responsive-layout, and touch-target tests do not replace it.

## Supporting material

  * [Employee directory operation](../../README.md#employee-directory-and-profile-privacy)
  * [Accessibility acceptance](../accessibility/employee-directory.md)
  * [Approved design](../superpowers/specs/2026-11-28-employee-people-directory-design.md)
  * [Implementation plan](../superpowers/plans/2026-11-29-employee-people-directory.md)
