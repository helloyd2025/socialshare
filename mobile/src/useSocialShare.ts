import { useEffect, useMemo, useRef, useState } from "react";
import { AppState, Platform } from "react-native";
import * as SecureStore from "expo-secure-store";
import EventSource from "react-native-sse";
import { jwtDecode } from "jwt-decode";
import { Api, ApiError } from "./api";
import { demoState } from "./demo";
import type {
  Notice,
  TransactionKind,
  HandoffPlace,
  UserBook,
  Place,
  SavedPlace,
} from "./types";
import { normalizeHandoff } from "./handoff";

export const DEMO_ONLY = process.env.EXPO_PUBLIC_DEMO_ONLY === "1";

export function useSocialShare() {
  const [mode, setMode] = useState<"demo" | "live">("demo");
  const [base, setBase] = useState(
    process.env.EXPO_PUBLIC_API_URL ??
      (Platform.OS === "web" && typeof window !== "undefined"
        ? window.location.origin
        : "http://localhost:8080"),
  );
  const api = useMemo(() => new Api(base), [base]);
  const [token, setToken] = useState<string | null>(null);
  const [actor, setActor] = useState(1);
  const [data, setData] = useState(demoState);
  const [bookTitles, setBookTitles] = useState<Record<number, string>>({});
  const [notices, setNotices] = useState<Notice[]>([]);
  const [noticeStatus, setNoticeStatus] = useState("데모 알림");
  const [pages, setPages] = useState({ application: 0, loan: 0, giveaway: 0 });
  const [totals, setTotals] = useState({
    application: 1,
    loan: 1,
    giveaway: 1,
  });
  const [busy, setBusy] = useState(false);
  const lock = useRef(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [ready, setReady] = useState(false);
  const generation = useRef(0);
  const initialLoadToken = useRef<string | null>(null);
  api.token = token;
  const clearData = () => {
    initialLoadToken.current = null;
    setBookTitles({});
    setData({
      inventory: [],
      places: [],
      applications: [],
      loans: [],
      giveaways: [],
      extensions: [],
      meetings: {},
      savedPlaces: [],
    });
    setNotices([]);
    setPages({ application: 0, loan: 0, giveaway: 0 });
    setTotals({ application: 0, loan: 0, giveaway: 0 });
  };
  useEffect(() => {
    // Web tokens stay in memory. Native storage is bound to the API origin.
    if (DEMO_ONLY || Platform.OS === "web") {
      setReady(true);
      return;
    }
    SecureStore.getItemAsync("socialshare.session")
      .then((value) => {
        if (!value) return;
        const saved = JSON.parse(value);
        const claims = jwtDecode<{ id: number; exp: number }>(saved.token);
        if (claims.exp * 1000 <= Date.now())
          return SecureStore.deleteItemAsync("socialshare.session");
        setBase(saved.base);
        setToken(saved.token);
        setActor(Number(claims.id));
        clearData();
        setMode("live");
      })
      .catch(() =>
        setError("저장한 세션을 불러오지 못했습니다. 다시 로그인해 주세요."),
      )
      .finally(() => setReady(true));
  }, []);
  async function accept(accessToken?: string) {
    if (DEMO_ONLY)
      throw new Error("이 앱은 서버 연결이 필요 없는 데모판입니다.");
    if (!accessToken)
      throw new Error("서버가 로그인 토큰을 반환하지 않았습니다.");
    const claims = jwtDecode<{ id: number }>(accessToken);
    if (!Number.isSafeInteger(Number(claims.id)))
      throw new Error("사용자 정보를 읽을 수 없습니다.");
    generation.current++;
    clearData();
    api.token = accessToken;
    setToken(accessToken);
    setActor(Number(claims.id));
    setMode("live");
    if (Platform.OS !== "web")
      await SecureStore.setItemAsync(
        "socialshare.session",
        JSON.stringify({ token: accessToken, base }),
      );
  }
  async function logout() {
    generation.current++;
    setToken(null);
    api.token = null;
    clearData();
    if (Platform.OS !== "web")
      await SecureStore.deleteItemAsync("socialshare.session");
  }
  async function switchMode(next: "demo" | "live", url?: string) {
    if (DEMO_ONLY && next !== "demo")
      throw new Error("이 앱은 서버 연결이 필요 없는 데모판입니다.");
    if (url !== undefined) {
      const parsed = new URL(url);
      if (
        !["http:", "https:"].includes(parsed.protocol) ||
        parsed.username ||
        parsed.password ||
        parsed.search ||
        parsed.hash ||
        parsed.pathname !== "/"
      )
        throw new Error(
          "API 주소는 http(s)://호스트:포트 형식으로 입력해 주세요.",
        );
    }
    await logout();
    if (url) setBase(url.replace(/\/+$/, ""));
    setMode(next);
    setActor(1);
    setError("");
    setSuccess("");
    if (next === "demo") setData(demoState());
  }
  async function load(pageOverrides = pages) {
    if (mode === "demo" || !token) return;
    const g = generation.current;
    const [inventory, places, applications, loans, giveaways, savedPlaces] =
      await Promise.all([
        api.inventory(),
        api.places(),
        api.transactions("loan-applications", pageOverrides.application),
        api.transactions("loans", pageOverrides.loan),
        api.transactions("giveaways", pageOverrides.giveaway),
        api.savedPlaces(),
      ]);
    if (g !== generation.current) return;
    setData((d) => ({
      ...d,
      inventory,
      places,
      savedPlaces,
      applications: applications.items,
      loans: loans.items,
      giveaways: giveaways.items,
    }));
    setPages(pageOverrides);
    setTotals({
      application: applications.totalPages,
      loan: loans.totalPages,
      giveaway: giveaways.totalPages,
    });
  }
  async function run(job: () => Promise<void>, message?: string) {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    setSuccess("");
    try {
      await job();
      if (message) setSuccess(message);
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) await logout();
      setError(
        e instanceof Error
          ? e.message
          : "처리하지 못했습니다. 다시 시도해 주세요.",
      );
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  const reload = useRef(load);
  reload.current = load;
  const report = useRef(run);
  report.current = run;
  useEffect(() => {
    // Native token storage may finish after React renders the new session.
    // Wait for the login operation to release its lock before loading lists.
    if (
      ready &&
      mode === "live" &&
      token &&
      !busy &&
      initialLoadToken.current !== token
    ) {
      initialLoadToken.current = token;
      void run(() => load());
    }
  }, [ready, mode, token, api, busy]);
  useEffect(() => {
    if (mode !== "live" || !token) return;
    let stream: EventSource | null = null;
    const start = () => {
      stream?.close();
      setNoticeStatus("알림 연결 중");
      stream = new EventSource(
        `${api.base}/api/v1/notifications/subscribe/${actor}`,
        {
          headers: { Authorization: `Bearer ${token}` },
          pollingInterval: 5000,
        },
      );
      stream.addEventListener("open", () =>
        setNoticeStatus("실시간 알림 연결됨"),
      );
      stream.addEventListener("error", () =>
        setNoticeStatus("연결 재시도 중 · 거래는 새로고침 가능"),
      );
      stream.addEventListener("notification" as any, (event: any) => {
        try {
          const notice = JSON.parse(event.data) as Notice;
          setNotices((old) =>
            notice.eventId && old.some((n) => n.eventId === notice.eventId)
              ? old
              : [notice, ...old].slice(0, 100),
          );
          void report.current(() => reload.current());
        } catch {
          setNoticeStatus("알림을 읽지 못했습니다. 거래를 새로고침해 주세요.");
        }
      });
    };
    start();
    const listener = AppState.addEventListener("change", (state) => {
      if (state === "active") {
        start();
        void report.current(() => reload.current());
      } else stream?.close();
    });
    return () => {
      stream?.close();
      listener.remove();
    };
  }, [mode, token, actor, api]);
  async function paginate(kind: TransactionKind, delta: number) {
    await load({ ...pages, [kind]: pages[kind] + delta });
  }
  async function rememberPlace(
    value: HandoffPlace,
    id?: number,
    active = true,
  ) {
    if (value.visibility !== "PUBLIC" || !value.address?.trim())
      throw new Error("내 위치에는 정확한 주소와 좌표를 저장해 주세요.");
    const g = generation.current,
      place = normalizeHandoff(value);
    const existing = data.savedPlaces.find(
      (p) =>
        p.place.visibility === place.visibility &&
        Math.round(p.place.lat * 1e6) === Math.round(place.lat * 1e6) &&
        Math.round(p.place.lon * 1e6) === Math.round(place.lon * 1e6) &&
        (p.place.address ?? null) === (place.address ?? null),
    );
    const current =
      id === undefined ? undefined : data.savedPlaces.find((p) => p.id === id);
    if (mode === "demo" && id !== undefined && existing && existing.id !== id)
      throw new Error("이미 저장한 위치입니다. 기존 위치를 선택해 주세요.");
    const count = current?.storageLocationId
      ? data.inventory.filter((b) => b.locationId === current.storageLocationId)
          .length
      : 0;
    const linkedSource = (b: UserBook) =>
      !!current &&
      (b.handoffSourcePlaceId != null
        ? b.handoffSourcePlaceId === current.id
        : !!b.handoffSourcePlace &&
          b.handoffSourcePlace.lat === current.place.lat &&
          b.handoffSourcePlace.lon === current.place.lon &&
          b.handoffSourcePlace.address === current.place.address);
    const linked = data.inventory.filter(linkedSource);
    const locked = data.inventory.some(
      (b) =>
        ((!!current?.storageLocationId &&
          b.locationId === current.storageLocationId) ||
          linkedSource(b)) &&
        !["AVAILABLE", "HIDDEN"].includes(b.status),
    );
    if (mode === "demo" && locked)
      throw new Error("거래 중인 책의 위치는 수정할 수 없어요.");
    if (mode === "demo" && count > 0 && place.visibility === "AREA")
      throw new Error("보관 중인 책이 있어 정확한 위치를 유지해야 해요.");
    const row: SavedPlace =
      mode === "live"
        ? await api.rememberPlace(place, id, active)
        : id === undefined && existing
          ? existing
          : {
              ...current,
              id: id ?? Date.now(),
              place,
              active,
              storageLocationId:
                place.visibility === "AREA" ? null : current?.storageLocationId,
              storedBookCount: count,
              referenced: count > 0 || linked.length > 0,
              locked: false,
              requiresExactLocation: false,
            };
    if (g === generation.current)
      setData((d) => ({
        ...d,
        savedPlaces: [row, ...d.savedPlaces.filter((p) => p.id !== row.id)],
        places: d.places
          .filter(
            (p) =>
              !(
                current?.storageLocationId &&
                !row.storageLocationId &&
                p.id === current.storageLocationId
              ),
          )
          .map((p) =>
            p.id === row.storageLocationId
              ? {
                  ...p,
                  label: row.place.label,
                  address: row.place.address ?? "",
                  lat: row.place.lat,
                  lon: row.place.lon,
                  is_active: row.active !== false,
                }
              : p,
          ),
        inventory:
          mode === "demo"
            ? d.inventory.map((b) => ({
                ...b,
                ...(row.storageLocationId &&
                b.locationId === row.storageLocationId
                  ? { lat: row.place.lat, lon: row.place.lon }
                  : {}),
                ...(linkedSource(b) ? { handoffSourcePlace: row.place } : {}),
              }))
            : d.inventory,
      }));
    return row;
  }
  async function resolveStoragePlace(id: number, seed?: SavedPlace) {
    const selected = seed ?? data.savedPlaces.find((p) => p.id === id);
    if (
      !selected ||
      selected.active === false ||
      selected.place.visibility !== "PUBLIC"
    )
      throw new Error("활성 상태의 정확한 위치를 선택해 주세요.");
    const g = generation.current;
    const row: Place =
      mode === "live"
        ? await api.resolveStoragePlace(id)
        : {
            id: selected.storageLocationId ?? Date.now(),
            label: selected.place.label,
            address: selected.place.address ?? "",
            lat: selected.place.lat,
            lon: selected.place.lon,
            is_active: true,
          };
    if (g === generation.current)
      setData((d) => ({
        ...d,
        places: [row, ...d.places.filter((p) => p.id !== row.id)],
        savedPlaces: d.savedPlaces.map((p) =>
          p.id === id ? { ...p, storageLocationId: row.id } : p,
        ),
      }));
    return row;
  }
  async function addStoragePlace(value: Omit<Place, "id">) {
    const saved = await rememberPlace(
      {
        visibility: "PUBLIC",
        label: value.label,
        address: value.address,
        lat: value.lat,
        lon: value.lon,
      },
      undefined,
      value.is_active,
    );
    return resolveStoragePlace(saved.id, saved);
  }
  return {
    mode,
    base,
    api,
    token,
    actor,
    data,
    setData,
    bookTitles,
    setBookTitles,
    notices,
    setNotices,
    noticeStatus,
    pages,
    totals,
    busy,
    error,
    success,
    ready,
    run,
    load,
    accept,
    logout,
    switchMode,
    paginate,
    rememberPlace,
    addStoragePlace,
    resolveStoragePlace,
    setSuccess,
  };
}
export type Social = ReturnType<typeof useSocialShare>;
