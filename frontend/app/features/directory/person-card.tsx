import { Avatar, Card, CardActionArea, CardContent, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";
import { Link as RouterLink, useLocation } from "react-router";

import type { DirectoryPersonSummary } from "../../api/generated/types.gen";
import { directoryDisplayName, directoryInitials } from "./model";

let pendingFocusPersonId: string | null = null;

export function rememberDirectoryFocusTarget(personId: string): void {
  pendingFocusPersonId = personId;
}

export function consumeDirectoryFocusTarget(): string | null {
  const personId = pendingFocusPersonId;
  pendingFocusPersonId = null;
  return personId;
}

export function PersonCard({ person }: { person: DirectoryPersonSummary }): ReactElement {
  const location = useLocation();
  const displayName = directoryDisplayName(person);
  const hasPhoto = person.photoUrl !== undefined && person.photoUrl.length > 0;

  return (
    <Card sx={{ height: "100%" }} variant="outlined">
      <CardActionArea
        component={RouterLink}
        data-directory-person-id={person.personId}
        onClick={() => rememberDirectoryFocusTarget(person.personId)}
        sx={{ alignItems: "stretch", display: "flex", height: "100%" }}
        to={{
          pathname: `/directory/people/${encodeURIComponent(person.personId)}`,
          search: location.search,
        }}
      >
        <CardContent sx={{ width: "100%" }}>
          <Stack direction="row" spacing={2} sx={{ alignItems: "flex-start" }}>
            <Avatar
              alt={hasPhoto ? displayName : undefined}
              src={hasPhoto ? person.photoUrl : undefined}
              sx={{ bgcolor: "secondary.main", height: 56, width: 56 }}
            >
              {hasPhoto ? null : directoryInitials(person)}
            </Avatar>
            <Stack spacing={0.5} sx={{ minWidth: 0 }}>
              <Typography component="h2" sx={{ fontWeight: 750 }} variant="h6">
                {displayName}
              </Typography>
              <Typography color="text.secondary" variant="body2">
                {person.jobRole}
              </Typography>
              {person.team !== null && (
                <Typography color="text.secondary" variant="body2">
                  {person.team}
                </Typography>
              )}
            </Stack>
          </Stack>
          {person.snippet !== null && (
            <Typography sx={{ mt: 2 }} variant="body2">
              {person.snippet}
            </Typography>
          )}
        </CardContent>
      </CardActionArea>
    </Card>
  );
}
