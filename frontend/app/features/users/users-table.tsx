import {
  FormControl,
  FormControlLabel,
  FormLabel,
  IconButton,
  Paper,
  Radio,
  RadioGroup,
  Stack,
  SvgIcon,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TablePagination,
  TableRow,
  TableSortLabel,
  TextField,
  Typography,
} from "@mui/material";
import type { ReactElement } from "react";

import type { AdminPositionOption } from "../positions/model";
import type { User } from "./model";

export type SortField = "fullName" | "email" | "team" | "jobRole" | "supplierName";
export type SearchField = SortField;
export type SortDirection = "asc" | "desc";

const columns: { field: SortField; label: string }[] = [
  { field: "fullName", label: "Full name" },
  { field: "email", label: "Email" },
  { field: "team", label: "Team" },
  { field: "jobRole", label: "Job role" },
  { field: "supplierName", label: "Supplier" },
];

export type UsersTableProps = {
  users: User[];
  positions: AdminPositionOption[];
  sortField: SortField;
  sortDirection: SortDirection;
  searchField: SearchField;
  searchQuery: string;
  currentUserId: string;
  page: number;
  rowsPerPage: 25 | 50 | 100;
  totalElements: number;
  onSortChange: (field: SortField) => void;
  onSearchFieldChange: (field: SearchField) => void;
  onSearchQueryChange: (query: string) => void;
  onPageChange: (page: number) => void;
  onRowsPerPageChange: (rowsPerPage: 25 | 50 | 100) => void;
  onEdit: (user: User) => void;
  onDelete: (user: User) => void;
};

export function UsersTable(props: UsersTableProps): ReactElement {
  const positions = new Map(props.positions.map((position) => [position.id, position]));
  return (
    <Stack spacing={2}>
      <TextField
        fullWidth
        label="Search users"
        type="search"
        value={props.searchQuery}
        onChange={(event) => props.onSearchQueryChange(event.target.value.slice(0, 200))}
        slotProps={{ htmlInput: { maxLength: 200 } }}
      />
      <FormControl component="fieldset">
        <FormLabel component="legend">Search by</FormLabel>
        <RadioGroup
          row
          value={props.searchField}
          onChange={(event) => props.onSearchFieldChange(event.target.value as SearchField)}
        >
          {columns.map(({ field, label }) => (
            <FormControlLabel control={<Radio />} key={field} label={label} value={field} />
          ))}
        </RadioGroup>
      </FormControl>
      {props.users.length === 0 ? (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">
            {props.searchQuery.length > 0 ? "No users match your search." : "No users found."}
          </Typography>
        </Paper>
      ) : (
        <TableContainer
          component={Paper}
          elevation={0}
          sx={{ border: "1px solid", borderColor: "divider" }}
        >
          <Table aria-label="Users">
            <TableHead>
              <TableRow>
                {columns.slice(0, 2).map(({ field, label }) => (
                  <TableCell
                    key={field}
                    sortDirection={props.sortField === field ? props.sortDirection : false}
                    sx={{ fontWeight: 750, whiteSpace: "nowrap" }}
                  >
                    <TableSortLabel
                      active={props.sortField === field}
                      direction={props.sortField === field ? props.sortDirection : "asc"}
                      onClick={() => props.onSortChange(field)}
                    >
                      {label}
                    </TableSortLabel>
                  </TableCell>
                ))}
                <TableCell sx={{ fontWeight: 750 }}>Position</TableCell>
                <TableCell sx={{ fontWeight: 750 }}>Manager</TableCell>
                {columns.slice(2).map(({ field, label }) => (
                  <TableCell
                    key={field}
                    sortDirection={props.sortField === field ? props.sortDirection : false}
                    sx={{ fontWeight: 750, whiteSpace: "nowrap" }}
                  >
                    <TableSortLabel
                      active={props.sortField === field}
                      direction={props.sortField === field ? props.sortDirection : "asc"}
                      onClick={() => props.onSortChange(field)}
                    >
                      {label}
                    </TableSortLabel>
                  </TableCell>
                ))}
                <TableCell align="right" sx={{ fontWeight: 750 }}>
                  Actions
                </TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {props.users.map(
                // eslint-disable-next-line complexity -- legacy complexity debt
                (user) => {
                  const position =
                    user.positionId === null ? null : (positions.get(user.positionId) ?? null);
                  const manager = position?.managerPositionId
                    ? (positions.get(position.managerPositionId) ?? null)
                    : null;
                  const managerLabel =
                    manager === null
                      ? "—"
                      : manager.occupant === null
                        ? `Vacant — ${manager.jobRoleName}`
                        : `${manager.occupant.fullName} — ${manager.jobRoleName}`;
                  return (
                    <TableRow key={user.id} hover>
                      <TableCell sx={{ fontWeight: 650 }}>{user.fullName}</TableCell>
                      <TableCell>{user.email}</TableCell>
                      <TableCell>
                        {user.positionId === null
                          ? "No position"
                          : (position?.id ?? "Unknown position")}
                      </TableCell>
                      <TableCell>{position === null ? "—" : managerLabel}</TableCell>
                      <TableCell>{position?.teamName ?? "—"}</TableCell>
                      <TableCell>{position?.jobRoleName ?? "—"}</TableCell>
                      <TableCell>{user.supplierName ?? "—"}</TableCell>
                      <TableCell align="right">
                        <IconButton
                          aria-label={`Edit ${user.fullName}`}
                          onClick={() => props.onEdit(user)}
                          size="small"
                        >
                          <SvgIcon fontSize="small" aria-hidden="true">
                            <path d="M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zm17.71-10.04a1 1 0 0 0 0-1.42l-2.5-2.5a1 1 0 0 0-1.42 0l-1.96 1.96 3.75 3.75 2.13-1.79z" />
                          </SvgIcon>
                        </IconButton>
                        <IconButton
                          aria-label={`Delete ${user.fullName}`}
                          disabled={user.id === props.currentUserId}
                          onClick={() => props.onDelete(user)}
                          size="small"
                        >
                          <SvgIcon fontSize="small" aria-hidden="true">
                            <path d="M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM8 9h8v10H8V9zm7.5-5-1-1h-5l-1 1H5v2h14V4z" />
                          </SvgIcon>
                        </IconButton>
                      </TableCell>
                    </TableRow>
                  );
                },
              )}
            </TableBody>
          </Table>
        </TableContainer>
      )}
      <TablePagination
        component="div"
        count={props.totalElements}
        page={props.page}
        rowsPerPage={props.rowsPerPage}
        rowsPerPageOptions={[25, 50, 100]}
        onPageChange={(_event, page) => props.onPageChange(page)}
        onRowsPerPageChange={(event) =>
          props.onRowsPerPageChange(Number(event.target.value) as 25 | 50 | 100)
        }
      />
    </Stack>
  );
}
