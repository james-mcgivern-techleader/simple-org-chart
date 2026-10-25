import { Alert, Box, Button, CircularProgress, Link as MuiLink, Stack, Typography } from "@mui/material";
import { useEffect, useState, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { TeamColourKey } from "../org-chart/team-colour-key";
import { listTeams, type TeamListResult } from "../teams/api";
import { loadFullOrgChartImage } from "./api";

type ImageResource = { url: string; signal: AbortSignal; release: () => void };
type ImageState =
  | { status: "loading" | "error" }
  | { status: "decoding" | "loaded"; resource: ImageResource };

function FullOrgChartGeneration({ request, retry }: { request: ApiRequest; retry: () => void }): ReactElement {
  const [image, setImage] = useState<ImageState>({ status: "loading" });
  const [teams, setTeams] = useState<TeamListResult | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    let objectUrl: string | null = null;
    const release = () => {
      if (objectUrl === null) return;
      URL.revokeObjectURL(objectUrl);
      objectUrl = null;
    };

    void loadFullOrgChartImage(request, controller.signal).then((result) => {
      if (controller.signal.aborted) return;
      if (result.status === "failure") {
        setImage({ status: "error" });
        return;
      }
      try {
        objectUrl = URL.createObjectURL(result.image);
        setImage({ status: "decoding", resource: { url: objectUrl, signal: controller.signal, release } });
      } catch {
        setImage({ status: "error" });
      }
    });
    void listTeams((input, init = {}) => request(input, { ...init, signal: controller.signal })).then((result) => {
      if (!controller.signal.aborted) setTeams(result);
    });

    return () => {
      controller.abort();
      release();
    };
  }, [request]);

  const resource = image.status === "decoding" || image.status === "loaded" ? image.resource : null;
  const failed = image.status === "error" || teams?.status === "failure";

  function download(): void {
    if (image.status !== "loaded" || image.resource.signal.aborted) return;
    const anchor = document.createElement("a");
    anchor.href = image.resource.url;
    anchor.download = "full-org-chart.svg";
    document.body.appendChild(anchor);
    try {
      anchor.click();
    } finally {
      anchor.remove();
    }
  }

  return (
    <Stack spacing={2.5}>
      <Box>
        <Button onClick={download} disabled={image.status !== "loaded"} variant="outlined">Download SVG</Button>
      </Box>
      {(image.status === "loading" || image.status === "decoding") && (
        <Box sx={{ display: "grid", minHeight: 100, placeItems: "center" }}>
          <CircularProgress aria-label="Loading full org chart" />
        </Box>
      )}
      {image.status === "error" && <Alert severity="error">We couldn’t load the full org chart. Please try again.</Alert>}
      {resource !== null && (
        <Box
          component="section"
          aria-label="Full organisation chart"
          tabIndex={0}
          sx={{ overflow: "auto", maxHeight: "70vh", maxWidth: "100%", minWidth: 0, border: "1px solid", borderColor: "divider" }}
        >
          <Box
            component="img"
            src={resource.url}
            alt="Full organisation chart"
            sx={{ display: "block", width: "auto", height: "auto", maxWidth: "none" }}
            onLoad={() => {
              if (!resource.signal.aborted) setImage({ status: "loaded", resource });
            }}
            onError={() => {
              if (resource.signal.aborted) return;
              resource.release();
              setImage({ status: "error" });
            }}
          />
        </Box>
      )}
      {teams?.status === "success" && <TeamColourKey teams={teams.teams} />}
      {teams?.status === "failure" && <Alert severity="warning">We couldn’t load the team colour key.</Alert>}
      {failed && <Box><Button onClick={retry} variant="outlined">Retry</Button></Box>}
    </Stack>
  );
}

export function FullOrgChartPage(): ReactElement {
  const { request } = useSession();
  const [generation, setGeneration] = useState(0);

  return (
    <Stack spacing={3.5} sx={{ minWidth: 0 }}>
      <Stack spacing={1.5}>
        <MuiLink component={RouterLink} to="/org-chart" underline="hover" sx={{ alignSelf: "flex-start", fontWeight: 700 }}>
          Back to org chart
        </MuiLink>
        <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Full Org Chart
        </Typography>
        <Typography color="text.secondary" sx={{ fontSize: "1.08rem" }}>
          View the whole organisation. Scroll horizontally and vertically to explore the full chart, or download the SVG.
        </Typography>
      </Stack>
      {/* Remounting gives each retry sole ownership of its requests and object URL. */}
      <FullOrgChartGeneration key={generation} request={request} retry={() => setGeneration((current) => current + 1)} />
    </Stack>
  );
}
