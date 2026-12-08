import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../auth/AuthContext";
import { createAuthGateway, createTestSession } from "../test/authTestUtils";
import OrganisationGate from "./OrganisationGate";
import {
  OrganisationProvider,
  type OrganisationApi,
} from "./OrganisationContext";
import type { OrganisationSummary } from "../services/api";

const createdOrganisation: OrganisationSummary = {
  id: "org-1",
  name: "Northstar Planning",
  createdAt: "2025-01-01T00:00:00.000Z",
  role: "OWNER",
};

function renderOrganisationApp(api: OrganisationApi) {
  const auth = createAuthGateway(createTestSession());
  return render(
    <AuthProvider authClient={auth.gateway}>
      <OrganisationProvider api={api}>
        <MemoryRouter initialEntries={["/"]}>
          <Routes>
            <Route element={<OrganisationGate />}>
              <Route path="/" element={<p>Organisation workspace</p>} />
            </Route>
          </Routes>
        </MemoryRouter>
      </OrganisationProvider>
    </AuthProvider>,
  );
}

describe("OrganisationGate", () => {
  it("loads the user's organisations and opens the workspace when one exists", async () => {
    const api: OrganisationApi = {
      list: vi.fn(async () => [createdOrganisation]),
      create: vi.fn(async () => createdOrganisation),
    };
    renderOrganisationApp(api);

    expect(await screen.findByText("Organisation workspace")).toBeInTheDocument();
    expect(api.list).toHaveBeenCalledOnce();
  });

  it("shows an empty state and creates an organisation through the API", async () => {
    const user = userEvent.setup();
    const api: OrganisationApi = {
      list: vi.fn(async () => []),
      create: vi.fn(async () => createdOrganisation),
    };
    renderOrganisationApp(api);

    expect(await screen.findByRole("heading", { name: "Create your organisation" }))
      .toBeInTheDocument();
    await user.type(
      screen.getByLabelText("Organisation name"),
      createdOrganisation.name,
    );
    await user.click(await screen.findByRole("button", { name: "Create organisation" }));

    expect(await screen.findByText("Organisation workspace")).toBeInTheDocument();
    expect(api.create).toHaveBeenCalledWith(createdOrganisation.name);
  });
});
