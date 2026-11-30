import { Alert, Box, Button, CircularProgress, Pagination, Stack, Typography } from "@mui/material";
import { useEffect, type ReactElement } from "react";
import { useSearchParams } from "react-router";

import { PageHeader } from "../../components/page-header";
import { PeopleSearch } from "./people-search";
import { PersonCard } from "./person-card";
import { useDirectorySearch } from "./use-directory-search";

const PAGE_SIZE = 25;

function readPage(value: string | null): number {
  if (value === null || !/^\d+$/u.test(value)) return 0;
  const page = Number(value);
  return Number.isSafeInteger(page) ? page : 0;
}

export function DirectoryPage(): ReactElement {
  const [searchParams, setSearchParams] = useSearchParams();
  const query = searchParams.get("query") ?? "";
  const page = readPage(searchParams.get("page"));
  const { state, retry } = useDirectorySearch({ query, page, size: PAGE_SIZE });

  useEffect(() => {
    if (state.status !== "loaded" || state.page.totalPages === 0 || page < state.page.totalPages) {
      return;
    }
    const next = new URLSearchParams(searchParams);
    const correctedPage = state.page.totalPages - 1;
    if (correctedPage === 0) next.delete("page");
    else next.set("page", String(correctedPage));
    setSearchParams(next, { replace: true });
  }, [page, searchParams, setSearchParams, state]);

  function changeQuery(nextQuery: string): void {
    const next = new URLSearchParams(searchParams);
    if (nextQuery.length === 0) next.delete("query");
    else next.set("query", nextQuery);
    next.delete("page");
    setSearchParams(next, { replace: true });
  }

  function changePage(nextPage: number): void {
    const next = new URLSearchParams(searchParams);
    if (nextPage === 0) next.delete("page");
    else next.set("page", String(nextPage));
    setSearchParams(next);
  }

  return (
    <Stack spacing={3.5}>
      <PageHeader
        description="Find colleagues by name, team, skills, location and other visible profile details."
        title="Directory"
      />
      <PeopleSearch onChange={changeQuery} value={query} />
      {state.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 220, placeItems: "center" }}>
          <CircularProgress aria-label="Loading directory" />
        </Box>
      )}
      {state.status === "error" && (
        <Alert
          action={
            <Button color="inherit" onClick={retry} size="small">
              Try again
            </Button>
          }
          severity="error"
        >
          We couldn’t load the directory.
        </Alert>
      )}
      {state.status === "loaded" && state.page.people.length === 0 && (
        <Box sx={{ py: 8, textAlign: "center" }}>
          <Typography component="h2" variant="h6">
            No people found
          </Typography>
          <Typography color="text.secondary" sx={{ mt: 0.75 }} variant="body2">
            {query.length === 0
              ? "There are no positioned people in the directory yet."
              : "Try a different name, skill, team or location."}
          </Typography>
        </Box>
      )}
      {state.status === "loaded" && state.page.people.length > 0 && (
        <Stack spacing={3}>
          <Typography color="text.secondary" variant="body2">
            {state.page.totalElements} {state.page.totalElements === 1 ? "person" : "people"}
          </Typography>
          <Box
            sx={{
              display: "grid",
              gap: 2,
              gridTemplateColumns: {
                xs: "minmax(0, 1fr)",
                sm: "repeat(2, minmax(0, 1fr))",
                md: "repeat(3, minmax(0, 1fr))",
              },
            }}
          >
            {state.page.people.map((person) => (
              <PersonCard key={person.personId} person={person} />
            ))}
          </Box>
          {state.page.totalPages > 1 && (
            <Pagination
              count={state.page.totalPages}
              onChange={(_event, value) => changePage(value - 1)}
              page={page + 1}
              shape="rounded"
              showFirstButton
              showLastButton
              sx={{ alignSelf: "center" }}
            />
          )}
        </Stack>
      )}
    </Stack>
  );
}
