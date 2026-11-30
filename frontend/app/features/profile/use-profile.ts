import { useCallback, useEffect, useRef, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { loadProfile, removeProfilePhoto, saveProfile, uploadProfilePhoto } from "./api";
import type { Profile, ProfileDraft, ProfileResource } from "./model";

export type ProfileSaveStatus =
  "idle" | "saving" | "saved" | "stale" | "precondition-required" | "reporting-cycle" | "error";

export type ProfileLoadState =
  | { status: "loading" }
  | { status: "loaded"; profile: Profile; etag: string; saveStatus: ProfileSaveStatus }
  | { status: "error" };

type UseProfileResult = {
  state: ProfileLoadState;
  save: (input: ProfileDraft) => Promise<ProfileResource | false>;
  reload: () => Promise<boolean>;
  uploadPhoto: (photo: File) => Promise<boolean>;
  removePhoto: () => Promise<boolean>;
};

export function useProfile(): UseProfileResult {
  const { refresh, request } = useSession();
  const [state, setState] = useState<ProfileLoadState>({ status: "loading" });
  const mounted = useRef(true);
  const loadVersion = useRef(0);
  const loadAbort = useRef<AbortController | null>(null);
  const saveInFlight = useRef(false);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      loadAbort.current?.abort();
    };
  }, []);

  const runLoad = useCallback(
    async (initial: boolean): Promise<boolean> => {
      loadAbort.current?.abort();
      const controller = new AbortController();
      loadAbort.current = controller;
      const version = ++loadVersion.current;
      const startedDuringSave = saveInFlight.current;
      const abortableRequest: ApiRequest = (input, init = {}) =>
        request(input, { ...init, signal: controller.signal });
      const result = await loadProfile(abortableRequest);
      if (
        controller.signal.aborted ||
        startedDuringSave ||
        version !== loadVersion.current ||
        !mounted.current
      ) {
        return false;
      }
      if (result.status !== "success") {
        if (initial) setState({ status: "error" });
        return false;
      }
      setState((current) => ({
        status: "loaded",
        profile: result.resource.profile,
        etag: result.resource.etag,
        saveStatus: initial && current.status === "loaded" ? current.saveStatus : "idle",
      }));
      return true;
    },
    [request],
  );

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect -- the loader updates state only after its awaited request
    void runLoad(true);
    return () => loadAbort.current?.abort();
  }, [runLoad]);

  const reload = useCallback(() => runLoad(false), [runLoad]);

  const save = useCallback(
    async (input: ProfileDraft): Promise<ProfileResource | false> => {
      loadAbort.current?.abort();
      loadVersion.current += 1;
      saveInFlight.current = true;
      if (mounted.current) {
        setState((current) =>
          current.status === "loaded" ? { ...current, saveStatus: "saving" } : current,
        );
      }

      const result = await saveProfile(request, input);
      if (result.status !== "success") {
        saveInFlight.current = false;
        if (mounted.current) {
          setState((current) =>
            current.status === "loaded"
              ? {
                  ...current,
                  saveStatus:
                    result.status === "reporting-cycle" ||
                    result.status === "stale" ||
                    result.status === "precondition-required"
                      ? result.status
                      : "error",
                }
              : current,
          );
        }
        return false;
      }

      if (mounted.current) {
        setState({
          status: "loaded",
          profile: result.resource.profile,
          etag: result.resource.etag,
          saveStatus: "saving",
        });
      }
      try {
        await refresh();
      } catch {
        saveInFlight.current = false;
        if (mounted.current) {
          setState({
            status: "loaded",
            profile: result.resource.profile,
            etag: result.resource.etag,
            saveStatus: "error",
          });
        }
        return false;
      }
      saveInFlight.current = false;
      if (mounted.current) {
        setState({
          status: "loaded",
          profile: result.resource.profile,
          etag: result.resource.etag,
          saveStatus: "saved",
        });
      }
      return result.resource;
    },
    [refresh, request],
  );

  const uploadPhoto = useCallback(
    async (photo: File): Promise<boolean> => {
      const result = await uploadProfilePhoto(request, photo);
      return result.status === "success" ? reload() : false;
    },
    [reload, request],
  );

  const removePhoto = useCallback(async (): Promise<boolean> => {
    const result = await removeProfilePhoto(request);
    return result.status === "success" ? reload() : false;
  }, [reload, request]);

  return { state, save, reload, uploadPhoto, removePhoto };
}
