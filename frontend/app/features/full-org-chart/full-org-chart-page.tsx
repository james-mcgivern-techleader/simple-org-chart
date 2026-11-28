import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Link as MuiLink,
  Stack,
  Typography,
} from "@mui/material";
import { useEffect, useRef, useState, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";
import {
  TransformComponent,
  TransformWrapper,
  type ReactZoomPanPinchContentRef,
} from "react-zoom-pan-pinch";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { TeamColourKey } from "../org-chart/team-colour-key";
import { listTeams, type TeamListResult } from "../teams/api";
import { loadFullOrgChartImage } from "./api";

type ImageResource = { url: string; signal: AbortSignal; release: () => void };
type ImageState =
  { status: "loading" | "error" } | { status: "decoding" | "loaded"; resource: ImageResource };

function showChartFromTopCentre(
  setTransform: ReactZoomPanPinchContentRef["setTransform"],
  viewport: HTMLElement | null,
  chart: HTMLImageElement | null,
): void {
  if (viewport === null || chart === null || chart.naturalWidth === 0) return;
  void setTransform((viewport.clientWidth - chart.naturalWidth) / 2, 0, 1, 0);
}

function downloadObjectUrl(url: string, filename: string): void {
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = filename;
  document.body.appendChild(anchor);
  try {
    anchor.click();
  } finally {
    anchor.remove();
  }
}

// eslint-disable-next-line max-lines-per-function -- legacy complexity debt
function FullOrgChartGeneration({
  request,
  retry,
}: {
  request: ApiRequest;
  retry: () => void;
}): ReactElement {
  const [image, setImage] = useState<ImageState>({ status: "loading" });
  const [teams, setTeams] = useState<TeamListResult | null>(null);
  const chartViewport = useRef<HTMLElement>(null);
  const chartImage = useRef<HTMLImageElement>(null);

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
        setImage({
          status: "decoding",
          resource: { url: objectUrl, signal: controller.signal, release },
        });
      } catch {
        setImage({ status: "error" });
      }
    });
    void listTeams((input, init = {}) =>
      request(input, { ...init, signal: controller.signal }),
    ).then((result) => {
      if (!controller.signal.aborted) setTeams(result);
    });

    return () => {
      controller.abort();
      release();
    };
  }, [request]);

  const resource = image.status === "decoding" || image.status === "loaded" ? image.resource : null;
  const failed = image.status === "error" || teams?.status === "failure";

  function downloadSvg(): void {
    if (image.status !== "loaded" || image.resource.signal.aborted) return;
    downloadObjectUrl(image.resource.url, "full-org-chart.svg");
  }

  function downloadPng(): void {
    const chart = chartImage.current;
    if (image.status !== "loaded" || image.resource.signal.aborted || chart === null) return;
    const { naturalWidth: width, naturalHeight: height } = chart;
    if (width === 0 || height === 0) return;
    const canvas = document.createElement("canvas");
    canvas.width = width;
    canvas.height = height;
    const context = canvas.getContext("2d");
    if (context === null) return;
    context.drawImage(chart, 0, 0, width, height);
    canvas.toBlob((blob) => {
      if (blob === null || image.resource.signal.aborted) return;
      const url = URL.createObjectURL(blob);
      try {
        downloadObjectUrl(url, "full-org-chart.png");
      } finally {
        URL.revokeObjectURL(url);
      }
    }, "image/png");
  }

  return (
    <Stack spacing={2.5}>
      <Stack direction="row" spacing={1} useFlexGap sx={{ flexWrap: "wrap" }}>
        <Button onClick={downloadSvg} disabled={image.status !== "loaded"} variant="outlined">
          Download SVG
        </Button>
        <Button onClick={downloadPng} disabled={image.status !== "loaded"} variant="outlined">
          Download PNG
        </Button>
      </Stack>
      {(image.status === "loading" || image.status === "decoding") && (
        <Box sx={{ display: "grid", minHeight: 100, placeItems: "center" }}>
          <CircularProgress aria-label="Loading full org chart" />
        </Box>
      )}
      {image.status === "error" && (
        <Alert severity="error">We couldn’t load the full org chart. Please try again.</Alert>
      )}
      {resource !== null && (
        <TransformWrapper
          initialScale={1}
          minScale={0.1}
          maxScale={4}
          keyboard={{ disabled: false, panStep: 40, zoomStep: 0.2 }}
        >
          {({ setTransform, zoomIn, zoomOut }) => (
            <Stack spacing={1.25}>
              <Stack direction="row" spacing={1} useFlexGap sx={{ flexWrap: "wrap" }}>
                <Button
                  onClick={() => void zoomIn()}
                  disabled={image.status !== "loaded"}
                  size="small"
                  variant="outlined"
                >
                  Zoom in
                </Button>
                <Button
                  onClick={() => void zoomOut()}
                  disabled={image.status !== "loaded"}
                  size="small"
                  variant="outlined"
                >
                  Zoom out
                </Button>
                <Button
                  onClick={() =>
                    showChartFromTopCentre(setTransform, chartViewport.current, chartImage.current)
                  }
                  disabled={image.status !== "loaded"}
                  size="small"
                  variant="outlined"
                >
                  Reset view
                </Button>
              </Stack>
              <Box
                ref={chartViewport}
                component="section"
                aria-label="Full organisation chart"
                sx={{
                  overflow: "hidden",
                  height: "70vh",
                  maxWidth: "100%",
                  minWidth: 0,
                  bgcolor: "background.paper",
                  border: "1px solid",
                  borderColor: "divider",
                }}
              >
                <TransformComponent
                  wrapperStyle={{ width: "100%", height: "100%" }}
                  contentProps={{ id: "full-org-chart-transform" }}
                >
                  <Box
                    ref={chartImage}
                    component="img"
                    src={resource.url}
                    alt="Full organisation chart"
                    sx={{ display: "block", width: "auto", height: "auto", maxWidth: "none" }}
                    onLoad={(event) => {
                      if (resource.signal.aborted) return;
                      showChartFromTopCentre(
                        setTransform,
                        chartViewport.current,
                        event.currentTarget,
                      );
                      setImage({ status: "loaded", resource });
                    }}
                    onError={() => {
                      if (resource.signal.aborted) return;
                      resource.release();
                      setImage({ status: "error" });
                    }}
                  />
                </TransformComponent>
              </Box>
            </Stack>
          )}
        </TransformWrapper>
      )}
      {teams?.status === "success" && <TeamColourKey teams={teams.teams} />}
      {teams?.status === "failure" && (
        <Alert severity="warning">We couldn’t load the team colour key.</Alert>
      )}
      {failed && (
        <Box>
          <Button onClick={retry} variant="outlined">
            Retry
          </Button>
        </Box>
      )}
    </Stack>
  );
}

export function FullOrgChartPage(): ReactElement {
  const { request } = useSession();
  const [generation, setGeneration] = useState(0);

  return (
    <Stack spacing={3.5} sx={{ minWidth: 0 }}>
      <Stack spacing={1.5}>
        <MuiLink
          component={RouterLink}
          to="/org-chart"
          underline="hover"
          sx={{ alignSelf: "flex-start", fontWeight: 700 }}
        >
          Back to org chart
        </MuiLink>
        <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Full Org Chart
        </Typography>
        <Typography color="text.secondary" sx={{ fontSize: "1.08rem" }}>
          View the whole organisation. Drag to move and use the mouse wheel or controls to zoom, or
          download the SVG or PNG.
        </Typography>
      </Stack>
      {/* Remounting gives each retry sole ownership of its requests and object URL. */}
      <FullOrgChartGeneration
        key={generation}
        request={request}
        retry={() => setGeneration((current) => current + 1)}
      />
    </Stack>
  );
}
