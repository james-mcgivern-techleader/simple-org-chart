import { useCallback, useEffect, useRef, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { loadProfile, saveProfile } from "./api";
import type { Profile, ProfileInput } from "./model";

export type ProfileSaveStatus = "idle" | "saving" | "saved" | "reporting-cycle" | "error";

export type ProfileLoadState =
  | { status: "loading" }
  | { status: "loaded"; profile: Profile; saveStatus: ProfileSaveStatus }
  | { status: "error" };

type UseProfileResult = {
  state: ProfileLoadState;
  save: (input: ProfileInput) => Promise<boolean>;
};

export function useProfile(): UseProfileResult {
  const { refresh, request } = useSession();
  const [state, setState] = useState<ProfileLoadState>({ status: "loading" });
  const mounted = useRef(true);
  const loadVersion = useRef(0);
  const saveInFlight = useRef(false);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    const version = ++loadVersion.current;
    const startedDuringSave = saveInFlight.current;
    const abortableRequest: ApiRequest = (input, init = {}) =>
      request(input, {
        ...init,
        signal: controller.signal,
      });

    void loadProfile(abortableRequest).then((result) => {
      if (controller.signal.aborted || startedDuringSave || version !== loadVersion.current) {
        return;
      }
      setState((current) =>
        result.status === "success"
          ? {
              status: "loaded",
              profile: result.profile,
              saveStatus: current.status === "loaded" ? current.saveStatus : "idle",
            }
          : { status: "error" },
      );
    });

    return () => {
      controller.abort();
    };
  }, [request]);

  const save = useCallback(
    async (input: ProfileInput): Promise<boolean> => {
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
                  saveStatus: result.status === "reporting-cycle" ? "reporting-cycle" : "error",
                }
              : current,
          );
        }
        return false;
      }

      if (mounted.current) {
        setState({ status: "loaded", profile: result.profile, saveStatus: "saving" });
      }
      try {
        await refresh();
      } catch {
        saveInFlight.current = false;
        if (mounted.current) {
          setState({ status: "loaded", profile: result.profile, saveStatus: "error" });
        }
        return false;
      }
      saveInFlight.current = false;
      if (mounted.current) {
        setState({ status: "loaded", profile: result.profile, saveStatus: "saved" });
      }
      return true;
    },
    [refresh, request],
  );

  return { state, save };
}
