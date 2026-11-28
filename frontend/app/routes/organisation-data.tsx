import type { ReactElement } from "react";

import { AdminOnly } from "../components/admin-only";
import { OrganisationDataHomePage } from "../features/organisation-data/organisation-data-home-page";

export default function OrganisationDataRoute(): ReactElement {
  return (
    <AdminOnly resourceName="organisation data">
      <OrganisationDataHomePage />
    </AdminOnly>
  );
}
