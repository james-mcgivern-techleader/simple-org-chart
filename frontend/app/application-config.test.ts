import { afterEach, describe, expect, it } from "vitest";

import { getApplicationConfig } from "./application-config";

type ConfigurableWindow = Window & { __APP_CONFIG__?: unknown };

const configurableWindow = window as ConfigurableWindow;
const defaultBranding = {
  title: "Simple Org Chart",
  iconUrl: "",
  faviconUrl: "/favicon.svg",
};

afterEach(() => {
  delete configurableWindow.__APP_CONFIG__;
});

describe("getApplicationConfig", () => {
  it("reads valid runtime branding", () => {
    configurableWindow.__APP_CONFIG__ = {
      branding: {
        title: "Acme People",
        iconUrl: "/branding/acme.svg",
        faviconUrl: "https://assets.example.test/favicon.png",
      },
    };

    expect(getApplicationConfig()).toEqual({
      branding: {
        title: "Acme People",
        iconUrl: "/branding/acme.svg",
        faviconUrl: "https://assets.example.test/favicon.png",
      },
    });
  });

  it.each([
    undefined,
    null,
    {},
    { branding: null },
    { branding: { title: "   ", iconUrl: "", faviconUrl: "/favicon.svg" } },
    { branding: { title: "Acme", iconUrl: 42, faviconUrl: "/favicon.svg" } },
    { branding: { title: "Acme", iconUrl: "", faviconUrl: false } },
  ])("falls back when runtime branding is missing or malformed", (runtimeConfig) => {
    configurableWindow.__APP_CONFIG__ = runtimeConfig;

    expect(getApplicationConfig()).toEqual({ branding: defaultBranding });
  });

  it("normalizes whitespace-only asset URLs", () => {
    configurableWindow.__APP_CONFIG__ = {
      branding: {
        title: "Acme People",
        iconUrl: "   ",
        faviconUrl: "\t",
      },
    };

    expect(getApplicationConfig()).toEqual({
      branding: {
        title: "Acme People",
        iconUrl: "",
        faviconUrl: "/favicon.svg",
      },
    });
  });
});
