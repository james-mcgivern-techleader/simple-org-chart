import { Alert, Button, CircularProgress, Stack, Typography } from "@mui/material";
import { useEffect, useRef, useState, type ComponentProps } from "react";
import { useSearchParams } from "react-router";

import { AdminOnly } from "../../components/admin-only";
import { PageHeader } from "../../components/page-header";
import { UserDialog } from "../users/user-dialog";
import { isUuid, type AdminPositionOption } from "./model";
import { PositionDeleteDialog } from "./position-delete-dialog";
import { PositionDialog } from "./position-dialog";
import { PositionFillDialog } from "./position-fill-dialog";
import { PositionsTable } from "./positions-table";
import { usePositions } from "./use-positions";

type Action =
  { mode: "create" } | { mode: "fill" | "create-person" | "delete"; position: AdminPositionOption };

// Keep a draft mounted while a different, previously submitted edit refreshes the catalogue.
// The parent keys this component by the requested position UUID.
function PositionEditor({ position, ...props }: ComponentProps<typeof PositionDialog>) {
  const [initialPosition, setInitialPosition] = useState(position);
  useEffect(() => {
    if (initialPosition || !position) return;
    let active = true;
    queueMicrotask(() => {
      if (active) setInitialPosition(position);
    });
    return () => {
      active = false;
    };
  }, [initialPosition, position]);
  return initialPosition ? <PositionDialog {...props} position={initialPosition} /> : null;
}

// eslint-disable-next-line max-lines-per-function, complexity -- legacy complexity debt
function AdminPositionsContent({ onRetry }: { onRetry: () => void }) {
  const positions = usePositions();
  const [params, setParams] = useSearchParams();
  const [action, setAction] = useState<Action | null>(null);
  const editIds = params.getAll("editPositionId");
  const editId = editIds.length === 1 && isUuid(editIds[0]) ? editIds[0].toLowerCase() : null;
  useEffect(() => {
    if (editId === null || params.get("editPositionId") === editId) return;
    const next = new URLSearchParams(params);
    next.set("editPositionId", editId);
    setParams(next, { replace: true });
  }, [editId, params, setParams]);
  const editedPosition =
    positions.state.status === "loaded" && editId !== null
      ? positions.state.positions.find((position) => position.id === editId)
      : undefined;
  // Returning to the same UUID opens a new editor, so resource identity alone
  // cannot authorize an earlier save to close the current draft.
  const editGeneration = useRef(0);
  useEffect(() => {
    editGeneration.current += 1;
    return () => {
      editGeneration.current += 1;
    };
  }, [editId]);
  const invalidLink =
    editIds.length > 0 &&
    (editId === null || (positions.state.status === "loaded" && !editedPosition));

  function closeEdit() {
    setParams(
      (current) => {
        const next = new URLSearchParams(current);
        next.delete("editPositionId");
        return next;
      },
      { replace: true },
    );
  }

  function openEdit(position: AdminPositionOption) {
    setAction(null);
    setParams(
      (current) => {
        const next = new URLSearchParams(current);
        next.set("editPositionId", position.id);
        return next;
      },
      { replace: true },
    );
  }

  function openAction(next: Action) {
    closeEdit();
    setAction(next);
  }

  return (
    <Stack spacing={3.5}>
      <PageHeader
        title="Manage positions"
        description="Manage roles, reporting relationships, and vacancies in the organisation."
        primaryAction={
          <Button
            variant="contained"
            disabled={positions.state.status !== "loaded"}
            onClick={() => openAction({ mode: "create" })}
          >
            Create position
          </Button>
        }
      />
      {positions.state.status === "loading" && <CircularProgress aria-label="Loading positions" />}
      {positions.state.status === "error" && (
        <Alert
          severity="error"
          action={
            <Button color="inherit" onClick={onRetry}>
              Retry
            </Button>
          }
        >
          We couldn’t load positions. Please try again.
        </Alert>
      )}
      {invalidLink && (
        <Alert
          severity="error"
          action={
            <Button color="inherit" onClick={closeEdit}>
              Dismiss
            </Button>
          }
        >
          Position could not be found.
        </Alert>
      )}
      {positions.state.status === "loaded" &&
        (positions.state.positions.length === 0 ? (
          <Typography>No positions found.</Typography>
        ) : (
          <PositionsTable
            positions={positions.state.positions}
            onEdit={openEdit}
            onFill={(position) => openAction({ mode: "fill", position })}
            onDelete={(position) => openAction({ mode: "delete", position })}
          />
        ))}
      {action?.mode === "create" && (
        <PositionDialog
          jobRolesState={positions.jobRolesState}
          teamsState={positions.teamsState}
          positionsState={positions.positionOptionsState}
          onSubmit={async (input) => {
            const success = await positions.create(input);
            if (success) setAction(null);
            return success;
          }}
          onClose={() => setAction(null)}
        />
      )}
      {editId !== null && (
        <PositionEditor
          key={editId}
          position={editedPosition}
          jobRolesState={positions.jobRolesState}
          teamsState={positions.teamsState}
          positionsState={positions.positionOptionsState}
          onSubmit={async (input) => {
            const submittedGeneration = editGeneration.current;
            const success = await positions.update(editId, input);
            if (success && editGeneration.current === submittedGeneration) closeEdit();
            return success;
          }}
          onClose={closeEdit}
        />
      )}
      {action?.mode === "delete" && (
        <PositionDeleteDialog
          key={action.position.id}
          position={action.position}
          hasReports={
            positions.state.status !== "loaded" ||
            positions.state.positions.some(
              (position) => position.managerPositionId === action.position.id,
            )
          }
          onDelete={async (id) => {
            const result = await positions.remove(id);
            if (result === "deleted") setAction(null);
            return result;
          }}
          onClose={() => setAction(null)}
        />
      )}
      {action?.mode === "fill" && (
        <PositionFillDialog
          key={action.position.id}
          position={action.position}
          onAssign={async (userId) => {
            const success = await positions.assign(action.position.id, userId);
            if (success) setAction(null);
            return success;
          }}
          onCreatePerson={() => setAction({ mode: "create-person", position: action.position })}
          onClose={() => setAction(null)}
        />
      )}
      {action?.mode === "create-person" && (
        <UserDialog
          key={action.position.id}
          mode="create"
          initialPositionId={action.position.id}
          positionsState={positions.positionOptionsState}
          onSubmit={async (input) => {
            const result = await positions.createPerson(input);
            if (result === "success") setAction(null);
            return result;
          }}
          onClose={() => setAction(null)}
        />
      )}
    </Stack>
  );
}

export function PositionsPage() {
  const [attempt, setAttempt] = useState(0);
  return (
    <AdminOnly resourceName="positions">
      <AdminPositionsContent key={attempt} onRetry={() => setAttempt((current) => current + 1)} />
    </AdminOnly>
  );
}
