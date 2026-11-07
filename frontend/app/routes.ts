import { index, route, type RouteConfig } from "@react-router/dev/routes";

export default [
  index("routes/home.tsx"),
  route("org-chart", "routes/org-chart.tsx"),
  route("full-org-chart", "routes/full-org-chart.tsx"),
  route("profile", "routes/profile.tsx"),
  route("users", "routes/users.tsx"),
  route("users/import", "routes/user-import.tsx"),
  route("organisation-data", "routes/organisation-data.tsx"),
  route("teams", "routes/teams.tsx"),
  route("job-roles", "routes/job-roles.tsx"),
  route("*", "routes/not-found.tsx"),
] satisfies RouteConfig;
