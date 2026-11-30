import {
  Alert,
  Avatar,
  Box,
  Button,
  CircularProgress,
  Paper,
  Stack,
  Typography,
} from "@mui/material";
import { useEffect, useState, type ChangeEvent, type ReactElement } from "react";

function initials(fullName: string): string {
  return fullName
    .trim()
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]?.toUpperCase())
    .join("");
}

export function ProfilePhotoEditor({
  fullName,
  onRemove,
  onUpload,
  photoUrl,
}: {
  fullName: string;
  onRemove: () => Promise<boolean>;
  onUpload: (file: File) => Promise<boolean>;
  photoUrl: string | null;
}): ReactElement {
  const [selection, setSelection] = useState<{ file: File; url: string } | null>(null);
  const [operation, setOperation] = useState<"idle" | "uploading" | "removing">("idle");
  const [error, setError] = useState<"upload" | "remove" | null>(null);

  useEffect(
    () => () => {
      if (selection) URL.revokeObjectURL(selection.url);
    },
    [selection],
  );

  function choose(event: ChangeEvent<HTMLInputElement>): void {
    const file = event.target.files?.[0];
    if (!file) return;
    setError(null);
    setSelection({ file, url: URL.createObjectURL(file) });
    event.target.value = "";
  }

  async function upload(): Promise<void> {
    if (!selection) return;
    setOperation("uploading");
    setError(null);
    const success = await onUpload(selection.file);
    setOperation("idle");
    if (!success) {
      setError("upload");
      return;
    }
    setSelection(null);
  }

  async function remove(): Promise<void> {
    setOperation("removing");
    setError(null);
    const success = await onRemove();
    setOperation("idle");
    if (!success) setError("remove");
  }

  const busy = operation !== "idle";
  const displayUrl = selection?.url ?? photoUrl;
  return (
    <Paper
      elevation={0}
      sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}
    >
      <Stack spacing={2.5}>
        <Box>
          <Typography component="h2" variant="h5">
            Profile photo
          </Typography>
          <Typography color="text.secondary" variant="body2">
            Upload a JPEG or PNG. The application safely processes the image before storing it.
          </Typography>
        </Box>
        {displayUrl ? (
          <Avatar
            alt={selection ? "Profile photo preview" : `${fullName} profile photo`}
            src={displayUrl}
            sx={{ height: 96, width: 96 }}
          />
        ) : (
          <Avatar aria-label={`${fullName} initials`} sx={{ height: 96, width: 96 }}>
            {initials(fullName)}
          </Avatar>
        )}
        {error === "upload" && (
          <Alert severity="error">
            We couldn’t upload your photo. Please choose a valid JPEG or PNG and try again.
          </Alert>
        )}
        {error === "remove" && (
          <Alert severity="error">We couldn’t remove your photo. Please try again.</Alert>
        )}
        {busy && <CircularProgress aria-label="Updating profile photo" size={28} />}
        <Stack direction={{ xs: "column", sm: "row" }} spacing={1.5}>
          <Button component="label" disabled={busy} variant="outlined">
            {photoUrl ? "Choose replacement" : "Choose photo"}
            <input
              accept="image/jpeg,image/png"
              aria-label="Choose profile photo"
              hidden
              onChange={choose}
              type="file"
            />
          </Button>
          {selection && (
            <Button disabled={busy} onClick={() => void upload()} variant="contained">
              Upload selected photo
            </Button>
          )}
          {photoUrl && (
            <Button color="error" disabled={busy} onClick={() => void remove()} variant="text">
              Remove photo
            </Button>
          )}
        </Stack>
      </Stack>
    </Paper>
  );
}
