import { validPoint, type Point } from "./locationModel.ts";

export interface PlaceMatch extends Point {
  id: string;
  title: string;
  address?: string;
}
type Properties = Record<string, unknown>;
const text = (p: Properties, key: string) =>
  typeof p[key] === "string" ? p[key].trim() : "";
export function formatAddress(p: Properties): string | undefined {
  const street = [text(p, "street"), text(p, "housenumber")]
    .filter(Boolean)
    .join(" ");
  const parts = [
    text(p, "countrycode").toUpperCase() === "KR" ? "" : text(p, "country"),
    text(p, "state"),
    text(p, "county"),
    text(p, "city"),
    text(p, "district"),
    text(p, "locality"),
    street,
  ];
  return [...new Set(parts.filter(Boolean))].join(" ") || undefined;
}
export function parsePlaces(data: unknown): PlaceMatch[] {
  if (
    !data ||
    typeof data !== "object" ||
    !Array.isArray((data as any).features)
  )
    throw new Error(
      "주소 검색 결과를 읽지 못했습니다. 잠시 후 다시 시도해 주세요.",
    );
  const seen = new Set<string>();
  return (data as any).features.flatMap((feature: any) => {
    const coordinates = feature?.geometry?.coordinates;
    const p = feature?.properties;
    if (
      feature?.geometry?.type !== "Point" ||
      !Array.isArray(coordinates) ||
      !p ||
      typeof p !== "object"
    )
      return [];
    const point = { lon: coordinates[0], lat: coordinates[1] };
    if (!validPoint(point)) return [];
    const address = formatAddress(p);
    const title = text(p, "name") || streetTitle(p) || address;
    if (!title) return [];
    const key = `${point.lat},${point.lon}:${title}`;
    if (seen.has(key)) return [];
    seen.add(key);
    return [{ ...point, address, title, id: key }];
  });
}
const streetTitle = (p: Properties) =>
  [text(p, "street"), text(p, "housenumber")].filter(Boolean).join(" ");

// The public Photon server is for occasional development lookups only. Deploy a
// dedicated Photon-compatible instance before serving production users.
export class Geocoder {
  private cache = new Map<string, { at: number; items: PlaceMatch[] }>();
  private queue: Promise<unknown> = Promise.resolve();
  private lastRequest = 0;
  private base: string;
  private fetcher: typeof fetch;
  private gap: number;
  private timeout: number;
  constructor(
    base: string,
    fetcher: typeof fetch = fetch,
    gap = 1100,
    timeout = 12000,
  ) {
    this.base = base;
    this.fetcher = fetcher;
    this.gap = gap;
    this.timeout = timeout;
  }
  private async request(
    path: string,
    params: URLSearchParams,
  ): Promise<PlaceMatch[]> {
    const key = `${path}?${params}`;
    const lookup = () => {
      const saved = this.cache.get(key);
      return saved && Date.now() - saved.at < 600000 ? saved.items : undefined;
    };
    const saved = lookup();
    if (saved) return saved;
    const job = this.queue.then(async () => {
      const cached = lookup();
      if (cached) return cached;
      let base: URL;
      try {
        base = new URL(this.base.replace(/\/+$/, "") + "/");
      } catch {
        throw new Error("주소 검색 서버 설정을 확인해 주세요.");
      }
      if (
        !["http:", "https:"].includes(base.protocol) ||
        base.username ||
        base.password ||
        base.search ||
        base.hash
      )
        throw new Error("주소 검색 서버 설정을 확인해 주세요.");
      const delay = this.gap - (Date.now() - this.lastRequest);
      if (delay > 0) await new Promise((resolve) => setTimeout(resolve, delay));
      this.lastRequest = Date.now();
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), this.timeout);
      try {
        const url = new URL(path, base);
        url.search = params.toString();
        const fetcher = this.fetcher;
        const response = await fetcher(url.toString(), {
          signal: controller.signal,
          credentials: "omit",
          headers: { Accept: "application/json" },
        });
        if (response.status === 429)
          throw new Error(
            "주소 검색 요청이 많습니다. 잠시 후 다시 시도해 주세요.",
          );
        if (!response.ok)
          throw new Error(
            "주소 검색 서비스에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요.",
          );
        const items = parsePlaces(await response.json());
        if (this.cache.size >= 100)
          this.cache.delete(this.cache.keys().next().value!);
        this.cache.set(key, { at: Date.now(), items });
        return items;
      } catch (error) {
        if (error instanceof Error && /주소 검색/.test(error.message))
          throw error;
        throw new Error(
          "주소 검색 응답이 없거나 네트워크에 문제가 있습니다. 다시 시도해 주세요.",
        );
      } finally {
        clearTimeout(timer);
      }
    });
    this.queue = job.catch(() => {});
    return job;
  }
  async search(query: string): Promise<PlaceMatch[]> {
    if (!query.trim() || query.length > 200)
      throw new Error("주소 또는 장소명을 1~200자로 입력해 주세요.");
    return this.request(
      "api/",
      new URLSearchParams({ q: query.trim(), limit: "8" }),
    );
  }
  async reverse(point: Point): Promise<string | undefined> {
    if (!validPoint(point)) throw new Error("올바른 위치를 선택해 주세요.");
    const params = new URLSearchParams({
      lat: String(point.lat),
      lon: String(point.lon),
      limit: "5",
      radius: "0.1",
    });
    // Avoid postcode/administrative area centroids being returned as addresses.
    params.append("layer", "house");
    params.append("layer", "street");
    const items = await this.request("reverse", params);
    return items.find((item) => item.address)?.address;
  }
}
