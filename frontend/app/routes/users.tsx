import {
  Alert,
  Box,
  CircularProgress,
  Link as MuiLink,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TableSortLabel,
  Typography,
} from "@mui/material";
import { useEffect, useMemo, useState, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../auth/session-context";

type User = {
  id: string;
  fullName: string;
  email: string;
  jobRole: string | null;
};

type SortField = "fullName" | "email" | "jobRole";
type SortDirection = "asc" | "desc";
type LoadState =
  | { status: "loading" }
  | { status: "loaded"; users: User[] }
  | { status: "error" };

const columns: { field: SortField; label: string }[] = [
  { field: "fullName", label: "Full name" },
  { field: "email", label: "Email" },
  { field: "jobRole", label: "Job role" },
];

const collator = new Intl.Collator(undefined, {
  numeric: true,
  sensitivity: "base",
});

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function decodeUsers(value: unknown): User[] | null {
  if (!Array.isArray(value)) {
    return null;
  }

  const decoded: User[] = [];
  for (const item of value) {
    if (
      !isRecord(item) ||
      typeof item.id !== "string" ||
      typeof item.fullName !== "string" ||
      typeof item.email !== "string" ||
      (item.jobRole !== null && typeof item.jobRole !== "string")
    ) {
      return null;
    }
    decoded.push({
      id: item.id,
      fullName: item.fullName,
      email: item.email,
      jobRole: item.jobRole,
    });
  }
  return decoded;
}

function compareUsers(
  left: User,
  right: User,
  field: SortField,
  direction: SortDirection,
): number {
  const leftValue = left[field] ?? "";
  const rightValue = right[field] ?? "";

  if (field === "jobRole") {
    const leftMissing = leftValue.trim().length === 0;
    const rightMissing = rightValue.trim().length === 0;
    if (leftMissing !== rightMissing) {
      return leftMissing ? 1 : -1;
    }
  }

  const comparison = collator.compare(leftValue, rightValue);
  if (comparison !== 0) {
    return direction === "asc" ? comparison : -comparison;
  }
  return collator.compare(left.fullName, right.fullName);
}

export function UsersRoute(): ReactElement {
  const { request } = useSession();
  const [loadState, setLoadState] = useState<LoadState>({ status: "loading" });
  const [sortField, setSortField] = useState<SortField>("fullName");
  const [sortDirection, setSortDirection] = useState<SortDirection>("asc");

  useEffect(() => {
    let active = true;

    async function loadUsers(): Promise<void> {
      try {
        const result = await request("/api/users");
        if (!active || result.kind === "anonymous") {
          return;
        }
        if (result.kind === "access-denied") {
          setLoadState({ status: "error" });
          return;
        }
        if (!result.response.ok) {
          setLoadState({ status: "error" });
          return;
        }
        const users = decodeUsers(await result.response.json());
        setLoadState(users ? { status: "loaded", users } : { status: "error" });
      } catch {
        if (active) {
          setLoadState({ status: "error" });
        }
      }
    }

    void loadUsers();
    return () => {
      active = false;
    };
  }, [request]);

  const sortedUsers = useMemo(() => {
    if (loadState.status !== "loaded") {
      return [];
    }
    return [...loadState.users].sort((left, right) => (
      compareUsers(left, right, sortField, sortDirection)
    ));
  }, [loadState, sortDirection, sortField]);

  function changeSort(field: SortField): void {
    if (field === sortField) {
      setSortDirection((current) => current === "asc" ? "desc" : "asc");
      return;
    }
    setSortField(field);
    setSortDirection("asc");
  }

  return (
    <Stack spacing={3.5}>
      <Stack spacing={1.5}>
        <MuiLink
          component={RouterLink}
          to="/"
          underline="hover"
          sx={{ alignSelf: "flex-start", fontWeight: 700 }}
        >
          Back to home
        </MuiLink>
        <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Manage users
        </Typography>
        <Typography color="text.secondary" sx={{ fontSize: "1.08rem" }}>
          View the people currently stored in the organisation.
        </Typography>
      </Stack>

      {loadState.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 200, placeItems: "center" }}>
          <CircularProgress aria-label="Loading users" />
        </Box>
      )}

      {loadState.status === "error" && (
        <Alert severity="error">We couldn’t load users. Please try again.</Alert>
      )}

      {loadState.status === "loaded" && loadState.users.length === 0 && (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">No users found.</Typography>
        </Paper>
      )}

      {loadState.status === "loaded" && loadState.users.length > 0 && (
        <TableContainer component={Paper} elevation={0} sx={{ border: "1px solid", borderColor: "divider" }}>
          <Table aria-label="Users">
            <TableHead>
              <TableRow>
                {columns.map(({ field, label }) => (
                  <TableCell
                    key={field}
                    sortDirection={sortField === field ? sortDirection : false}
                    sx={{ fontWeight: 750, whiteSpace: "nowrap" }}
                  >
                    <TableSortLabel
                      active={sortField === field}
                      direction={sortField === field ? sortDirection : "asc"}
                      onClick={() => changeSort(field)}
                    >
                      {label}
                    </TableSortLabel>
                  </TableCell>
                ))}
              </TableRow>
            </TableHead>
            <TableBody>
              {sortedUsers.map((user) => (
                <TableRow key={user.id} hover>
                  <TableCell sx={{ fontWeight: 650 }}>{user.fullName}</TableCell>
                  <TableCell>{user.email}</TableCell>
                  <TableCell>{user.jobRole?.trim() ? user.jobRole : "—"}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}
    </Stack>
  );
}

export default UsersRoute;
