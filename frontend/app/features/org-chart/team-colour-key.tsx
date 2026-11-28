import { Box, Typography } from "@mui/material";
import type { ReactElement } from "react";

import type { Team } from "../teams/model";

type TeamColourKeyItem = Pick<Team, "id" | "name" | "colour">;

export function TeamColourKey({ teams }: { teams: TeamColourKeyItem[] }): ReactElement | null {
  if (teams.length === 0) return null;

  return (
    <Box aria-label="Team colour key" component="section">
      <Typography component="h2" sx={{ fontSize: "0.9rem", fontWeight: 700, mb: 1 }}>
        Teams
      </Typography>
      <Box
        component="ul"
        sx={{
          display: "flex",
          flexWrap: "wrap",
          gap: { xs: 1.5, sm: 3 },
          listStyle: "none",
          m: 0,
          p: 0,
        }}
      >
        {teams.map((team) => (
          <Box
            component="li"
            key={team.id}
            sx={{ alignItems: "center", display: "flex", gap: 1, minWidth: "max-content" }}
          >
            <Box
              aria-label={`${team.name} colour: ${team.colour}`}
              role="img"
              sx={{
                bgcolor: team.colour,
                border: "1px solid",
                borderColor: "rgba(16, 24, 40, 0.22)",
                borderRadius: "2px",
                height: 14,
                width: 14,
              }}
            />
            <Typography component="span" sx={{ fontSize: "0.9rem" }}>
              {team.name}
            </Typography>
          </Box>
        ))}
      </Box>
    </Box>
  );
}
