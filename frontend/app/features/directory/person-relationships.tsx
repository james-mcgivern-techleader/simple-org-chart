import { Alert, Box, Link, Pagination, Stack, Typography } from "@mui/material";
import { useEffect, useRef, useState, type ReactElement } from "react";
import { Link as RouterLink, useLocation } from "react-router";

import type { ApiRequest } from "../../auth/session";
import type {
  DirectoryPersonSummary,
  DirectoryRelationshipPage,
} from "../../api/generated/types.gen";
import { useSession } from "../../auth/session-context";
import { listDirectoryRelationships, type DirectoryRelationshipKind } from "./api";
import { directoryDisplayName } from "./model";

const RELATIONSHIP_PAGE_SIZE = 10;

function relationshipHeading(label: string, total: number): string {
  return `${label}, ${total} ${total === 1 ? "person" : "people"}`;
}

function PersonLinks({ people }: { people: DirectoryPersonSummary[] }): ReactElement {
  const location = useLocation();
  return (
    <Stack component="ul" spacing={0.5} sx={{ listStyle: "none", m: 0, p: 0 }}>
      {people.map((person) => (
        <Box component="li" key={person.personId}>
          <Link
            component={RouterLink}
            to={{
              pathname: `/directory/people/${encodeURIComponent(person.personId)}`,
              search: location.search,
            }}
          >
            {directoryDisplayName(person)}
          </Link>
        </Box>
      ))}
    </Stack>
  );
}

function RelationshipSection({
  initial,
  kind,
  label,
  personId,
}: {
  initial: DirectoryRelationshipPage;
  kind: DirectoryRelationshipKind;
  label: string;
  personId: string;
}): ReactElement | null {
  const { request } = useSession();
  const [page, setPage] = useState(0);
  const activeController = useRef<AbortController | null>(null);
  const generation = useRef(0);
  const [state, setState] = useState<
    | { status: "ready"; people: DirectoryPersonSummary[] }
    | { status: "loading"; people: DirectoryPersonSummary[] }
    | { status: "error"; people: DirectoryPersonSummary[] }
  >({ status: "ready", people: initial.items });

  useEffect(
    () => () => {
      activeController.current?.abort();
      generation.current += 1;
    },
    [],
  );

  const pageCount = Math.ceil(initial.total / RELATIONSHIP_PAGE_SIZE);
  if (initial.total === 0) return null;

  async function changePage(nextPage: number): Promise<void> {
    activeController.current?.abort();
    generation.current += 1;
    if (nextPage === 0) {
      setPage(0);
      setState({ status: "ready", people: initial.items });
      return;
    }
    setPage(nextPage);
    setState((current) => ({ status: "loading", people: current.people }));
    const controller = new AbortController();
    activeController.current = controller;
    const requestGeneration = ++generation.current;
    const abortableRequest: ApiRequest = (input, init = {}) =>
      request(input, { ...init, signal: controller.signal });
    const result = await listDirectoryRelationships(
      abortableRequest,
      kind,
      personId,
      nextPage,
      RELATIONSHIP_PAGE_SIZE,
    );
    if (controller.signal.aborted || generation.current !== requestGeneration) return;
    activeController.current = null;
    setState((current) =>
      result.status === "success"
        ? { status: "ready", people: result.page.people }
        : { status: "error", people: current.people },
    );
  }

  return (
    <Stack spacing={1}>
      <Typography
        aria-label={relationshipHeading(label, initial.total)}
        component="h3"
        variant="subtitle2"
      >
        {label}
      </Typography>
      <PersonLinks people={state.people} />
      {state.status === "loading" && (
        <Typography aria-live="polite" color="text.secondary" variant="caption">
          Loading relationship page…
        </Typography>
      )}
      {state.status === "error" && (
        <Alert severity="error">We couldn’t load this relationship page.</Alert>
      )}
      {pageCount > 1 && (
        <Pagination
          count={pageCount}
          getItemAriaLabel={(type, requestedPage) =>
            type === "page"
              ? `Go to ${label.toLocaleLowerCase()} page ${requestedPage}`
              : `${type} ${label.toLocaleLowerCase()} page`
          }
          onChange={(_event, requestedPage) => void changePage(requestedPage - 1)}
          page={page + 1}
          size="small"
        />
      )}
    </Stack>
  );
}

export function PersonRelationships({
  directReports,
  managerChain,
  peers,
  personId,
}: {
  directReports: DirectoryRelationshipPage;
  managerChain: DirectoryRelationshipPage;
  peers: DirectoryRelationshipPage;
  personId: string;
}): ReactElement {
  return (
    <Stack spacing={2.5}>
      {managerChain.total > 0 && (
        <Stack spacing={1}>
          <Typography
            aria-label={relationshipHeading("Manager chain", managerChain.total)}
            component="h3"
            variant="subtitle2"
          >
            Manager chain
          </Typography>
          <PersonLinks people={managerChain.items} />
        </Stack>
      )}
      <RelationshipSection
        initial={directReports}
        key={`${personId}:direct-reports`}
        kind="direct-reports"
        label="Direct reports"
        personId={personId}
      />
      <RelationshipSection
        initial={peers}
        key={`${personId}:peers`}
        kind="peers"
        label="Peers"
        personId={personId}
      />
    </Stack>
  );
}
