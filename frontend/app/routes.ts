import { index, route, type RouteConfig } from "@react-router/dev/routes";

export default [
  index("routes/home.tsx"),
  route("org-chart", "routes/org-chart.tsx"),
  route("full-org-chart", "routes/full-org-chart.tsx"),
  route("profile", "routes/profile.tsx"),
  route("directory", "routes/directory.tsx"),
  route("directory/people/:personId", "routes/directory-person.tsx"),
  route("positions", "routes/positions.tsx"),
  route("users", "routes/users.tsx"),
  route("directory-fields", "routes/profile-fields.tsx"),
  route("organisation-data", "routes/organisation-data.tsx"),
  route("organisation-data/csv", "routes/organisation-data-csv.tsx"),
  route("organisation-data/json", "routes/organisation-data-json.tsx"),
  route("teams", "routes/teams.tsx"),
  route("job-roles", "routes/job-roles.tsx"),
  route("history", "routes/history.tsx"),
  route("*", "routes/not-found.tsx"),
] satisfies RouteConfig;
