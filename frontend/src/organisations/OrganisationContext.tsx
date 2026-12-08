import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { useAuth } from "../auth/AuthContext";
import {
  createOrganisation,
  fetchMyOrganisations,
  type OrganisationSummary,
} from "../services/api";

export interface OrganisationApi {
  list(): Promise<OrganisationSummary[]>;
  create(name: string): Promise<OrganisationSummary>;
}

interface OrganisationContextValue {
  organisations: OrganisationSummary[];
  selectedOrganisation: OrganisationSummary | null;
  isLoading: boolean;
  error: Error | null;
  refresh(): Promise<void>;
  createOrganisation(name: string): Promise<OrganisationSummary>;
  selectOrganisation(id: string): void;
}

interface OrganisationProviderProps {
  children: ReactNode;
  api?: OrganisationApi;
}

interface OrganisationState {
  organisations: OrganisationSummary[];
  selectedId: string | null;
  isLoading: boolean;
  error: Error | null;
}

const defaultOrganisationApi: OrganisationApi = {
  list: fetchMyOrganisations,
  create: createOrganisation,
};

const OrganisationContext = createContext<OrganisationContextValue | null>(null);

export function OrganisationProvider({
  children,
  api = defaultOrganisationApi,
}: OrganisationProviderProps) {
  const { user } = useAuth();
  const userId = user?.id ?? null;
  const requestId = useRef(0);
  const [state, setState] = useState<OrganisationState>({
    organisations: [],
    selectedId: null,
    isLoading: true,
    error: null,
  });

  const refresh = useCallback(async () => {
    if (!userId) {
      requestId.current += 1;
      setState({
        organisations: [],
        selectedId: null,
        isLoading: false,
        error: null,
      });
      return;
    }

    const currentRequestId = ++requestId.current;
    setState((current) => ({ ...current, isLoading: true, error: null }));
    try {
      const organisations = await api.list();
      if (requestId.current !== currentRequestId) {
        return;
      }
      setState((current) => ({
        organisations,
        selectedId: organisations.some((item) => item.id === current.selectedId)
          ? current.selectedId
          : organisations[0]?.id ?? null,
        isLoading: false,
        error: null,
      }));
    } catch (error) {
      if (requestId.current !== currentRequestId) {
        return;
      }
      setState((current) => ({
        ...current,
        isLoading: false,
        error: error instanceof Error ? error : new Error("Organisations could not be loaded."),
      }));
    }
  }, [api, userId]);

  useEffect(() => {
    void refresh();
    return () => {
      requestId.current += 1;
    };
  }, [refresh]);

  const create = useCallback(
    async (name: string) => {
      if (!userId) {
        throw new Error("Sign in before creating an organisation.");
      }
      const created = await api.create(name);
      setState((current) => ({
        organisations: [
          ...current.organisations.filter((item) => item.id !== created.id),
          created,
        ],
        selectedId: created.id,
        isLoading: false,
        error: null,
      }));
      return created;
    },
    [api, userId],
  );

  const select = useCallback(
    (id: string) => {
      if (!state.organisations.some((item) => item.id === id)) {
        throw new Error("Select an organisation returned by the backend.");
      }
      setState((current) => ({ ...current, selectedId: id }));
    },
    [state.organisations],
  );

  const value = useMemo<OrganisationContextValue>(
    () => ({
      ...state,
      selectedOrganisation:
        state.organisations.find((item) => item.id === state.selectedId) ?? null,
      refresh,
      createOrganisation: create,
      selectOrganisation: select,
    }),
    [create, refresh, select, state],
  );

  return (
    <OrganisationContext.Provider value={value}>
      {children}
    </OrganisationContext.Provider>
  );
}

export function useOrganisations(): OrganisationContextValue {
  const context = useContext(OrganisationContext);
  if (!context) {
    throw new Error("useOrganisations must be used within OrganisationProvider.");
  }
  return context;
}
