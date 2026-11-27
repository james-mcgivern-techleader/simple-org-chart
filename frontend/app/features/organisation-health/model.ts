import type { OrganisationHealthResponse } from "../../api/generated/types.gen";

export type OrganisationHealth = OrganisationHealthResponse;
export type OrganisationHealthOverview = OrganisationHealth["overview"];
export type OrganisationHealthAttention = NonNullable<OrganisationHealth["attention"]>;
export type OrganisationHealthPosition = OrganisationHealthAttention["rootCandidates"][number];
