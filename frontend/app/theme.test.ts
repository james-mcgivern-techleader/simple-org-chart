import { describe, expect, it } from "vitest";

import { appTheme } from "./theme";

describe("appTheme", () => {
  it("exposes the approved product palette", () => {
    expect(appTheme.palette.primary.main).toBe("#3157D5");
    expect(appTheme.palette.secondary.main).toBe("#17213B");
    expect(appTheme.palette.background.default).toBe("#F6F8FC");
    expect(appTheme.palette.text.secondary).toBe("#5F6B85");
  });

  it("uses the approved typography and shape", () => {
    expect(appTheme.typography.fontFamily).toBe(
      'system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif',
    );
    expect(appTheme.shape.borderRadius).toBe(10);
  });

  it("keeps pointer actions at least 44 pixels high", () => {
    expect(appTheme.components?.MuiButton?.styleOverrides?.root).toMatchObject({ minHeight: 44 });
    expect(appTheme.components?.MuiIconButton?.styleOverrides?.root).toMatchObject({
      minHeight: 44,
      minWidth: 44,
    });
  });
});
