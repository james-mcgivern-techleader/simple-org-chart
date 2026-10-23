import { Box, Button, Stack } from "@mui/material";
import type { ReactElement } from "react";

import type { ApiRequest } from "../../auth/session";
import type { UserSearchOption } from "../users/model";
import { UserSearchAutocomplete } from "../users/user-search-autocomplete";

type OrgChartSearchProps = {
  disabled: boolean;
  onSearch: (option: UserSearchOption) => void;
  request: ApiRequest;
  value: UserSearchOption | null;
  onValueChange: (option: UserSearchOption | null) => void;
};

export function OrgChartSearch({ disabled, onSearch, request, value, onValueChange }: OrgChartSearchProps): ReactElement {
  return (
    <Stack
      component="form"
      direction={{ xs: "column", sm: "row" }}
      spacing={2}
      onSubmit={(event) => {
        event.preventDefault();
        if (!disabled && value !== null) onSearch(value);
      }}
      onKeyDown={(event) => {
        // Autocomplete consumes Enter for selection. A later Enter on the
        // closed, selected input explicitly submits through the same form.
        if (event.key === "Enter" && event.target instanceof HTMLInputElement
          && event.target.getAttribute("aria-expanded") !== "true"
          && !event.nativeEvent.isComposing && !disabled && value !== null) {
          event.preventDefault();
          event.currentTarget.requestSubmit();
        }
      }}
    >
      <Box sx={{ flex: 1 }}>
        <UserSearchAutocomplete disabled={disabled} onChange={onValueChange} request={request} value={value} />
      </Box>
      <Button disabled={disabled || value === null} type="submit" variant="contained" sx={{ alignSelf: "flex-start" }}>
        Search
      </Button>
    </Stack>
  );
}
