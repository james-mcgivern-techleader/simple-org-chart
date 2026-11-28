export type ApplicationBranding = Readonly<{
  title: string;
  iconUrl: string;
  faviconUrl: string;
}>;

export type ApplicationConfig = Readonly<{
  branding: ApplicationBranding;
}>;

declare global {
  interface Window {
    __APP_CONFIG__?: unknown;
  }
}

const defaultBranding = Object.freeze<ApplicationBranding>({
  title: "Simple Org Chart",
  iconUrl: "",
  faviconUrl: "/favicon.svg",
});

const defaultConfig = Object.freeze<ApplicationConfig>({ branding: defaultBranding });

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

export function getApplicationConfig(): ApplicationConfig {
  if (typeof window === "undefined" || !isRecord(window.__APP_CONFIG__)) {
    return defaultConfig;
  }

  const branding = window.__APP_CONFIG__.branding;
  if (
    !isRecord(branding) ||
    typeof branding.title !== "string" ||
    branding.title.trim().length === 0 ||
    typeof branding.iconUrl !== "string" ||
    typeof branding.faviconUrl !== "string"
  ) {
    return defaultConfig;
  }

  return Object.freeze({
    branding: Object.freeze({
      title: branding.title,
      iconUrl: branding.iconUrl.trim().length > 0 ? branding.iconUrl : "",
      faviconUrl:
        branding.faviconUrl.trim().length > 0 ? branding.faviconUrl : defaultBranding.faviconUrl,
    }),
  });
}
