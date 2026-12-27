import type {
  Book,
  ExactLocation,
  Extension,
  Nearby,
  Page,
  Place,
  Tokens,
  Transaction,
  UserBook,
} from "./types.ts";

type Fetcher = typeof fetch;
export class ApiError extends Error {
  status: number;
  code: string;
  requestId?: string;
  constructor(status: number, code: string, requestId?: string) {
    const messages: Record<number, string> = {
      400: "입력 내용을 확인해 주세요.",
      401: "로그인이 만료되었습니다. 다시 로그인해 주세요.",
      403: "이 작업을 수행할 권한이 없습니다.",
      404: "검색 결과 또는 요청한 항목이 없습니다.",
      408: "확인 시간이 만료되었습니다. 다시 등록해 주세요.",
      409: "상태가 변경되었거나 처리할 수 없는 요청입니다. 새로고침해 주세요.",
      429: "요청이 많습니다. 잠시 후 다시 시도해 주세요.",
    };
    super(
      `${messages[status] ?? "서버에 문제가 발생했습니다."} (${code})${requestId ? ` · 요청 ${requestId}` : ""}`,
    );
    this.status = status;
    this.code = code;
    this.requestId = requestId;
  }
}
export class Api {
  base: string;
  token: string | null = null;
  constructor(base: string, privateFetch: Fetcher = fetch) {
    this.base = base.replace(/\/+$/, "");
    this.fetcher = privateFetch;
  }
  private fetcher: Fetcher;
  async request<T>(
    path: string,
    method = "GET",
    body?: unknown,
    bearer = this.token,
  ): Promise<T> {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 15000);
    try {
      const fetcher = this.fetcher;
      const response = await fetcher(`${this.base}/api/v1${path}`, {
        method,
        credentials: "include",
        signal: controller.signal,
        headers: {
          ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
          ...(bearer ? { Authorization: `Bearer ${bearer}` } : {}),
        },
        ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
      });
      const text = await response.text();
      let data: any;
      try {
        data = text ? JSON.parse(text) : undefined;
      } catch {
        data = undefined;
      }
      if (!response.ok)
        throw new ApiError(
          response.status,
          data?.code ?? `HTTP_${response.status}`,
          data?.requestId,
        );
      return data as T;
    } catch (e) {
      if (e instanceof ApiError) throw e;
      throw new Error(
        "서버에 연결하지 못했습니다. API 주소와 네트워크를 확인해 주세요.",
      );
    } finally {
      clearTimeout(timer);
    }
  }
  login(email: string, password: string) {
    return this.request<Tokens>(
      "/user/login",
      "POST",
      { email, password },
      null,
    );
  }
  signup(email: string, name: string, password: string) {
    return this.request<Tokens>(
      "/user/signup",
      "POST",
      { email, name, password },
      null,
    );
  }
  twoFactor(code: string, preAuth: string) {
    return this.request<Tokens>(
      "/user/2fa/authenticate",
      "POST",
      { code },
      preAuth,
    );
  }
  refresh() {
    return this.request<Tokens>("/user/reissue", "POST", undefined, null);
  }
  search(query: string, field = "title") {
    return this.request<Book[]>(
      `/books/search?${new URLSearchParams({ [field]: query, page_size: "20" })}`,
    );
  }
  nearby(isbn: string, lat: number, lon: number) {
    return this.request<Nearby[]>(
      `/books/${encodeURIComponent(isbn)}/locations?${new URLSearchParams({ user_lat: String(lat), user_lon: String(lon), page_size: "20" })}`,
    );
  }
  inventory() {
    return this.request<UserBook[]>("/user-books/inventory");
  }
  places() {
    return this.request<Place[]>("/locations/user/inventory");
  }
  savedPlaces() {
    return this.request<import("./types").SavedPlace[]>("/my-places");
  }
  rememberPlace(
    place: import("./types").HandoffPlace,
    id?: number,
    active = true,
  ) {
    if (place.visibility !== "PUBLIC" || !place.address?.trim())
      throw new Error("내 위치에는 정확한 주소와 좌표가 필요해요.");
    return this.request<import("./types").SavedPlace>(
      id === undefined ? "/my-places" : `/my-places/${id}`,
      id === undefined ? "POST" : "PATCH",
      { place, active },
    );
  }
  resolveStoragePlace(id: number) {
    return this.request<Place>(`/my-places/${id}/storage`, "POST");
  }
  deleteSavedPlace(id: number) {
    return this.request(`/my-places/${id}`, "DELETE");
  }
  createStoragePlace(body: unknown) {
    return this.request<Place>("/locations/register", "POST", body);
  }
  register(body: unknown) {
    return this.request<Book>("/user-books/register/request", "POST", body);
  }
  confirmRegistration(confirm: boolean) {
    return this.request(
      `/user-books/register/confirm?confirm=${confirm}`,
      "POST",
    );
  }
  updateBook(body: unknown) {
    return this.request("/user-books/inventory/update", "PATCH", body);
  }
  moveBookLocations(body: import("./bookLocationBatch").BatchRequest) {
    return this.request<{
      changedBooks: number;
      targetPlaceId: number;
      mode: string;
    }>("/user-books/inventory/locations/batch", "POST", body);
  }
  deleteBook(id: number) {
    return this.request(`/user-books/inventory/${id}/delete`, "DELETE");
  }
  savePlace(body: unknown, editing = false) {
    return this.request(
      editing ? "/locations/user/inventory/update" : "/locations/register",
      editing ? "PATCH" : "POST",
      body,
    );
  }
  deletePlace(id: number) {
    return this.request(`/locations/user/inventory/${id}/delete`, "DELETE");
  }
  transactions(kind: "loan-applications" | "loans" | "giveaways", page = 0) {
    return this.request<Page<Transaction>>(`/${kind}?page=${page}&size=20`);
  }
  loanAction(book: number, action: string, target?: number, comment?: string) {
    const params = new URLSearchParams();
    if (target !== undefined) params.set("loaner_id", String(target));
    if (comment) params.set("comment", comment);
    return this.request(`/books/${book}/loan/${action}?${params}`, "POST");
  }
  requestGiveaway(book: number, receiverLocationId: number, comment?: string) {
    return this.request(`/user-books/${book}/giveaways/requests`, "POST", {
      receiverLocationId,
      comment,
    });
  }
  giveawayAction(id: number, action: string) {
    return this.request(`/giveaways/${id}/${action}`, "POST");
  }
  meeting(kind: "loans" | "giveaways", id: number) {
    return this.request<import("./types").Meeting>(`/${kind}/${id}/location`);
  }
  proposeMeeting(
    kind: "loans" | "giveaways",
    id: number,
    place: { label: string; address: string; lat: number; lon: number },
  ) {
    return this.request<import("./types").Meeting>(
      `/${kind}/${id}/location`,
      "PUT",
      { ...place, shareWithParticipant: true },
    );
  }
  confirmMeeting(kind: "loans" | "giveaways", id: number, revision: number) {
    return this.request<import("./types").Meeting>(
      `/${kind}/${id}/location/confirm`,
      "POST",
      { revision },
    );
  }
  cancelApprovedLoan(id: number) {
    return this.request(`/loans/${id}/cancel`, "POST");
  }
  exact(kind: "loans" | "giveaways", id: number) {
    return this.request<import("./types").Meeting>(`/${kind}/${id}/location`);
  }
  extensions(id: number, page = 0) {
    return this.request<Page<Extension>>(
      `/loans/${id}/extensions?page=${page}&size=20`,
    );
  }
  extend(id: number, requestedDays: number, comment?: string) {
    return this.request(`/loans/${id}/extensions`, "POST", {
      requestedDays,
      comment,
    });
  }
  extensionAction(loan: number, id: number, action: string) {
    return this.request(`/loans/${loan}/extensions/${id}/${action}`, "POST");
  }
}
