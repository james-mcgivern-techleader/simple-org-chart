import { useParams } from "react-router";

import { DirectoryPage } from "../features/directory/directory-page";

export default function DirectoryPersonRoute() {
  const { personId } = useParams();
  return <DirectoryPage personId={personId} />;
}
