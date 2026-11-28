import type { ReactElement } from "react";

import { AdminOnly } from "../components/admin-only";
import { OrganisationDataPage } from "../features/organisation-data/organisation-data-page";

export default function OrganisationDataJsonRoute(): ReactElement {
  return (
    <AdminOnly resourceName="organisation data">
      <OrganisationDataPage />
    </AdminOnly>
  );
}
