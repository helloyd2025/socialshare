// Local preview only: fixed upstream, whitelisted operations, no app credentials.
export function createGeocodingProxy({
  base = "https://photon.komoot.io",
  fetcher = fetch,
  gap = 1100,
  timeout = 12000,
} = {}) {
  const origin = new URL(base.replace(/\/+$/, "") + "/");
  if (
    !["http:", "https:"].includes(origin.protocol) ||
    origin.username ||
    origin.password ||
    origin.search ||
    origin.hash
  )
    throw new Error("Invalid geocoding proxy upstream");
  const cache = new Map();
  let queue = Promise.resolve(),
    lastRequest = 0;
  return async (req, res) => {
    const reply = (status, body) => {
      res.writeHead(status, {
        "Content-Type": "application/json; charset=utf-8",
        "Cache-Control": "no-store",
      });
      res.end(JSON.stringify(body));
    };
    if (req.method !== "GET") {
      reply(405, { code: "METHOD_NOT_ALLOWED" });
      return;
    }
    const input = new URL(req.url, "http://localhost");
    const params = new URLSearchParams();
    let operation;
    if (input.pathname === "/geocoding/api/") {
      operation = "api/";
      const query = input.searchParams.get("q")?.trim();
      if (!query || query.length > 200) {
        reply(400, { code: "INVALID_QUERY" });
        return;
      }
      params.set("q", query);
      params.set("limit", "8");
    } else if (input.pathname === "/geocoding/reverse") {
      operation = "reverse";
      const lat = input.searchParams.get("lat"),
        lon = input.searchParams.get("lon");
      if (
        !lat?.trim() ||
        !lon?.trim() ||
        !Number.isFinite(Number(lat)) ||
        !Number.isFinite(Number(lon)) ||
        Math.abs(Number(lat)) > 90 ||
        Math.abs(Number(lon)) > 180
      ) {
        reply(400, { code: "INVALID_COORDINATES" });
        return;
      }
      params.set("lat", String(Number(lat)));
      params.set("lon", String(Number(lon)));
      params.set("limit", "5");
      params.set("radius", "0.1");
      params.append("layer", "house");
      params.append("layer", "street");
    } else {
      reply(404, { code: "RESOURCE_NOT_FOUND" });
      return;
    }
    const url = new URL(operation, origin);
    url.search = params.toString();
    const key = url.toString();
    const cached = () => {
      const item = cache.get(key);
      return item && Date.now() - item.time < 600000 ? item.value : undefined;
    };
    try {
      const job = queue.then(async () => {
        const previous = cached();
        if (previous) return previous;
        const delay = gap - (Date.now() - lastRequest);
        if (delay > 0)
          await new Promise((resolve) => setTimeout(resolve, delay));
        lastRequest = Date.now();
        const controller = new AbortController();
        const timer = setTimeout(() => controller.abort(), timeout);
        try {
          const response = await fetcher(key, {
            signal: controller.signal,
            credentials: "omit",
            headers: {
              Accept: "application/json",
              "User-Agent": "SocialShare-Development/1.0",
            },
          });
          if (!response.ok)
            throw Object.assign(new Error("Geocoding unavailable"), {
              status: response.status === 429 ? 429 : 502,
            });
          const value = await response.json();
          if (!Array.isArray(value?.features))
            throw new Error("Invalid response");
          if (cache.size >= 100) cache.delete(cache.keys().next().value);
          cache.set(key, { value, time: Date.now() });
          return value;
        } finally {
          clearTimeout(timer);
        }
      });
      queue = job.catch(() => {});
      reply(200, await job);
    } catch (error) {
      reply(error.status === 429 ? 429 : 502, {
        code: "GEOCODING_UNAVAILABLE",
      });
    }
  };
}
