import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";

vi.mock("react-router", async (importOriginal) => {
  const actual = await importOriginal<typeof import("react-router")>();
  return {
    ...actual,
    Links: () => <link data-react-router-links="true" />,
    Meta: () => <title>Simple Org Chart</title>,
    Scripts: () => <script data-react-router-scripts="true" />,
    ScrollRestoration: () => null,
  };
});

import { Layout } from "./root";

describe("Layout", () => {
  it("loads runtime branding after fallback metadata and before application scripts", () => {
    const markup = renderToStaticMarkup(<Layout><main>Page content</main></Layout>);

    const titlePosition = markup.indexOf("<title>Simple Org Chart</title>");
    const faviconPosition = markup.indexOf('href="/favicon.svg"');
    const configPosition = markup.indexOf('src="/app-config.js"');
    const scriptsPosition = markup.indexOf('data-react-router-scripts="true"');

    expect(titlePosition).toBeGreaterThan(-1);
    expect(faviconPosition).toBeGreaterThan(titlePosition);
    expect(configPosition).toBeGreaterThan(faviconPosition);
    expect(scriptsPosition).toBeGreaterThan(configPosition);
  });
});
