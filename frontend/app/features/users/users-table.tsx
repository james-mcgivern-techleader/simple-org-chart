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
  teamNames: ReadonlyMap<string, string>;
  jobRoleNames: ReadonlyMap<string, string>;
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

export function UsersTable({
  users,
  teamNames,
  jobRoleNames,
  sortField,
  sortDirection,
  searchField,
  searchQuery,
  currentUserId,
  page,
  rowsPerPage,
  totalElements,
  onSortChange,
  onSearchFieldChange,
  onSearchQueryChange,
  onPageChange,
  onRowsPerPageChange,
  onEdit,
  onDelete,
}: UsersTableProps): ReactElement {
  return (
    <Stack spacing={2}>
      <TextField
        fullWidth
        label="Search users"
        onChange={(event) => onSearchQueryChange(event.target.value.slice(0, 200))}
        slotProps={{ htmlInput: { maxLength: 200 } }}
        type="search"
        value={searchQuery}
      />
      <FormControl component="fieldset">
        <FormLabel component="legend">Search by</FormLabel>
        <RadioGroup
          onChange={(event) => onSearchFieldChange(event.target.value as SearchField)}
          row
          value={searchField}
        >
          {columns.map(({ field, label }) => (
            <FormControlLabel control={<Radio />} key={field} label={label} value={field} />
          ))}
        </RadioGroup>
      </FormControl>
      {users.length === 0 ? (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">
            {searchQuery.length > 0 ? "No users match your search." : "No users found."}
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
                {columns.map(({ field, label }) => (
                  <TableCell
                    key={field}
                    sortDirection={sortField === field ? sortDirection : false}
                    sx={{ fontWeight: 750, whiteSpace: "nowrap" }}
                  >
                    <TableSortLabel
                      active={sortField === field}
                      direction={sortField === field ? sortDirection : "asc"}
                      onClick={() => onSortChange(field)}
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
              {users.map((user) => (
                <TableRow key={user.id} hover>
                  <TableCell sx={{ fontWeight: 650 }}>{user.fullName}</TableCell>
                  <TableCell>{user.email}</TableCell>
                  <TableCell>
                    {user.teamId === null ? "—" : (teamNames.get(user.teamId) ?? "Unknown team")}
                  </TableCell>
                  <TableCell>
                    {user.jobRoleId === null
                      ? "—"
                      : (jobRoleNames.get(user.jobRoleId) ?? "Unknown job role")}
                  </TableCell>
                  <TableCell>{user.supplierName ?? "—"}</TableCell>
                  <TableCell align="right">
                    <IconButton
                      aria-label={`Edit ${user.fullName}`}
                      onClick={() => onEdit(user)}
                      size="small"
                    >
                      <SvgIcon fontSize="small" aria-hidden="true">
                        <path d="M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zm17.71-10.04a1 1 0 0 0 0-1.42l-2.5-2.5a1 1 0 0 0-1.42 0l-1.96 1.96 3.75 3.75 2.13-1.79z" />
                      </SvgIcon>
                    </IconButton>
                    <IconButton
                      aria-label={`Delete ${user.fullName}`}
                      disabled={user.id === currentUserId}
                      onClick={() => onDelete(user)}
                      size="small"
                    >
                      <SvgIcon fontSize="small" aria-hidden="true">
                        <path d="M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM8 9h8v10H8V9zm7.5-5-1-1h-5l-1 1H5v2h14V4z" />
                      </SvgIcon>
                    </IconButton>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}
      <TablePagination
        component="div"
        count={totalElements}
        onPageChange={(_event, nextPage) => onPageChange(nextPage)}
        onRowsPerPageChange={(event) =>
          onRowsPerPageChange(Number(event.target.value) as 25 | 50 | 100)
        }
        page={page}
        rowsPerPage={rowsPerPage}
        rowsPerPageOptions={[25, 50, 100]}
      />
    </Stack>
  );
}
