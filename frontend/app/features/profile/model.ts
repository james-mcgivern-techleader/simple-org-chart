import type { UserProfileResponse } from "../../api/generated/types.gen";

export type Profile = UserProfileResponse;

// The form permits an unselected role while the generated save request requires one.
export type ProfileInput = Pick<
  Profile,
  "fullName" | "managerPositionId" | "teamId" | "jobRoleId" | "supplierName"
>;
