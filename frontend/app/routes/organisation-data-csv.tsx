import type { ReactElement } from "react";

import { AdminOnly } from "../components/admin-only";
import { UserImportPage } from "../features/user-import/user-import-page";

export default function OrganisationDataCsvRoute(): ReactElement {
  return (
    <AdminOnly resourceName="user imports">
      <UserImportPage />
    </AdminOnly>
  );
}
