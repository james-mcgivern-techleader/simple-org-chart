import { useCallback, useEffect, useState } from "react";

import type {
  ProfileFieldDefinitionRequest,
  ProfileFieldDefinitionResponse,
} from "../../api/generated/types.gen";
import { useSession } from "../../auth/session-context";
import {
  createProfileFieldDefinition,
  deleteProfileFieldDefinition,
  listProfileFieldDefinitions,
  replaceProfileFieldDefinition,
  type DefinitionDeleteResult,
  type DefinitionSaveResult,
} from "./api";

export type ProfileFieldsState =
  | { status: "loading" }
  | { status: "error" }
  | { status: "loaded"; definitions: ProfileFieldDefinitionResponse[] };

export function useProfileFields(): {
  state: ProfileFieldsState;
  reload: () => void;
  save: (
    definition: ProfileFieldDefinitionResponse | null,
    input: ProfileFieldDefinitionRequest,
  ) => Promise<DefinitionSaveResult>;
  remove: (definition: ProfileFieldDefinitionResponse) => Promise<DefinitionDeleteResult>;
} {
  const { request } = useSession();
  const [generation, setGeneration] = useState(0);
  const [state, setState] = useState<ProfileFieldsState>({ status: "loading" });

  const reload = useCallback(() => {
    setState({ status: "loading" });
    setGeneration((current) => current + 1);
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    void listProfileFieldDefinitions((input, init = {}) =>
      request(input, { ...init, signal: controller.signal }),
    ).then((result) => {
      if (controller.signal.aborted) return;
      setState(
        result.status === "success"
          ? { status: "loaded", definitions: result.definitions }
          : { status: "error" },
      );
    });
    return () => controller.abort();
  }, [generation, request]);

  const save = useCallback(
    async (
      definition: ProfileFieldDefinitionResponse | null,
      input: ProfileFieldDefinitionRequest,
    ): Promise<DefinitionSaveResult> => {
      const result =
        definition === null
          ? await createProfileFieldDefinition(request, input)
          : await replaceProfileFieldDefinition(request, definition, input);
      if (result.status === "success") reload();
      return result;
    },
    [reload, request],
  );

  const remove = useCallback(
    async (definition: ProfileFieldDefinitionResponse): Promise<DefinitionDeleteResult> => {
      const result = await deleteProfileFieldDefinition(request, definition);
      if (result === "deleted") reload();
      return result;
    },
    [reload, request],
  );

  return { state, reload, save, remove };
}
