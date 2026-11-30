import {
  Alert,
  Avatar,
  Box,
  Button,
  CircularProgress,
  Divider,
  Paper,
  Stack,
  Typography,
} from "@mui/material";
import { useEffect, useMemo, useRef, type ReactElement } from "react";

import type { DirectoryFieldValue } from "../../api/generated/types.gen";
import { directoryDisplayName, directoryInitials } from "./model";
import { PersonFieldValue } from "./person-field-value";
import { PersonRelationships } from "./person-relationships";
import { useDirectoryPerson } from "./use-directory-person";

const ABOUT_KEYS = new Set(["preferredName", "pronouns"]);
const AVAILABILITY_KEYS = new Set(["location", "timeZone", "workingPattern"]);
const CONTACT_KEYS = new Set(["email", "phone"]);
const RESPONSIBILITY_KEYS = new Set(["responsibilities"]);
const SKILL_KEYS = new Set(["skills", "expertise"]);
const SYSTEM_KEYS = new Set([
  ...ABOUT_KEYS,
  ...AVAILABILITY_KEYS,
  ...CONTACT_KEYS,
  ...RESPONSIBILITY_KEYS,
  ...SKILL_KEYS,
  "links",
]);

function FieldSection({
  fields,
  title,
}: {
  fields: DirectoryFieldValue[];
  title: string;
}): ReactElement | null {
  if (fields.length === 0) return null;
  return (
    <Stack spacing={1.5}>
      <Typography component="h3" variant="h6">
        {title}
      </Typography>
      {fields.map((field) => (
        <PersonFieldValue field={field} key={field.definitionId} />
      ))}
    </Stack>
  );
}

function CloseButton({ onClose }: { onClose: () => void }): ReactElement {
  return (
    <Button onClick={onClose} size="small" variant="text">
      Close profile
    </Button>
  );
}

function LoadingDetail({ onClose }: { onClose: () => void }): ReactElement {
  return (
    <Paper
      aria-label="Person profile"
      component="aside"
      role="region"
      sx={{ minHeight: 320, p: 3 }}
      variant="outlined"
    >
      <Stack spacing={8} sx={{ alignItems: "flex-end" }}>
        <CloseButton onClose={onClose} />
        <CircularProgress aria-label="Loading person" />
      </Stack>
    </Paper>
  );
}

function UnavailableDetail({
  error,
  onClose,
  retry,
}: {
  error: boolean;
  onClose: () => void;
  retry: () => void;
}): ReactElement {
  return (
    <Paper
      aria-label="Person profile"
      component="aside"
      role="region"
      sx={{ minHeight: 320, p: 3 }}
      variant="outlined"
    >
      <Stack spacing={3}>
        <Box sx={{ alignSelf: "flex-end" }}>
          <CloseButton onClose={onClose} />
        </Box>
        {error ? (
          <Alert
            action={
              <Button color="inherit" onClick={retry} size="small">
                Try again
              </Button>
            }
            severity="error"
          >
            We couldn’t load this person.
          </Alert>
        ) : (
          <Alert severity="info">This person isn’t available in the directory.</Alert>
        )}
      </Stack>
    </Paper>
  );
}

export function PersonDetail({
  onClose,
  personId,
}: {
  onClose: () => void;
  personId: string;
}): ReactElement {
  const { state, retry } = useDirectoryPerson(personId);
  const heading = useRef<HTMLHeadingElement>(null);

  useEffect(() => {
    if (state.status === "loaded") heading.current?.focus();
  }, [personId, state.status]);

  useEffect(() => {
    function closeOnEscape(event: globalThis.KeyboardEvent): void {
      if (event.key === "Escape" && !event.defaultPrevented) onClose();
    }
    document.addEventListener("keydown", closeOnEscape);
    return () => document.removeEventListener("keydown", closeOnEscape);
  }, [onClose]);

  const groupedFields = useMemo(() => {
    if (state.status !== "loaded") return null;
    const fields = state.detail.fields;
    return {
      about: fields.filter((field) => ABOUT_KEYS.has(field.stableKey)),
      availability: fields.filter((field) => AVAILABILITY_KEYS.has(field.stableKey)),
      contact: fields.filter((field) => CONTACT_KEYS.has(field.stableKey)),
      responsibilities: fields.filter((field) => RESPONSIBILITY_KEYS.has(field.stableKey)),
      skills: fields.filter((field) => SKILL_KEYS.has(field.stableKey)),
      links: fields.filter((field) => field.type === "links" || field.stableKey === "links"),
      custom: fields.filter((field) => !SYSTEM_KEYS.has(field.stableKey) && field.type !== "links"),
    };
  }, [state]);

  if (state.status === "loading") {
    return <LoadingDetail onClose={onClose} />;
  }

  if (state.status === "unavailable" || state.status === "error") {
    return <UnavailableDetail error={state.status === "error"} onClose={onClose} retry={retry} />;
  }

  const { detail } = state;
  const displayName = directoryDisplayName(detail.summary);
  const hasPhoto = Boolean(detail.summary.photoUrl);
  const hasRelationships =
    detail.managerChain.total > 0 || detail.directReports.total > 0 || detail.peers.total > 0;
  return (
    <Paper
      aria-label={`${displayName} profile`}
      component="aside"
      role="region"
      sx={{ minWidth: 0, p: { xs: 2, sm: 3 } }}
      variant="outlined"
    >
      <Typography
        aria-live="polite"
        role="status"
        sx={{
          clip: "rect(0 0 0 0)",
          clipPath: "inset(50%)",
          height: 1,
          overflow: "hidden",
          position: "absolute",
          whiteSpace: "nowrap",
          width: 1,
        }}
      >
        Viewing {displayName}
      </Typography>
      <Stack spacing={3}>
        <Box sx={{ alignSelf: "flex-end" }}>
          <CloseButton onClose={onClose} />
        </Box>
        <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}>
          <Avatar
            alt={hasPhoto ? displayName : undefined}
            src={hasPhoto ? detail.summary.photoUrl : undefined}
            sx={{ bgcolor: "secondary.main", height: 72, width: 72 }}
          >
            {hasPhoto ? null : directoryInitials(detail.summary)}
          </Avatar>
          <Stack spacing={0.25} sx={{ minWidth: 0 }}>
            <Typography component="h2" ref={heading} tabIndex={-1} variant="h4">
              {displayName}
            </Typography>
            <Typography color="text.secondary">{detail.summary.jobRole}</Typography>
            {detail.summary.team !== null && (
              <Typography color="text.secondary" variant="body2">
                {detail.summary.team}
              </Typography>
            )}
          </Stack>
        </Stack>
        <Divider />
        {groupedFields !== null && (
          <>
            <FieldSection fields={groupedFields.about} title="About" />
            <FieldSection fields={groupedFields.availability} title="Availability" />
            <FieldSection fields={groupedFields.contact} title="Contact" />
            <FieldSection fields={groupedFields.responsibilities} title="Responsibilities" />
            <FieldSection fields={groupedFields.skills} title="Skills and expertise" />
            <FieldSection fields={groupedFields.custom} title="Custom fields" />
          </>
        )}
        {hasRelationships && (
          <Stack spacing={1.5}>
            <Typography component="h3" variant="h6">
              Organisation
            </Typography>
            <PersonRelationships
              directReports={detail.directReports}
              managerChain={detail.managerChain}
              peers={detail.peers}
              personId={personId}
            />
          </Stack>
        )}
        {groupedFields !== null && <FieldSection fields={groupedFields.links} title="Links" />}
      </Stack>
    </Paper>
  );
}
