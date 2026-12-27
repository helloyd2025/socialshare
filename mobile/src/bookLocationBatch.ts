import type { HandoffPlace, SavedPlace, UserBook } from "./types.ts";
import { normalizeHandoff } from "./handoff.ts";
export type MoveMode = "STORAGE" | "HANDOFF" | "BOTH";
export type BatchRequest = {
  books: { id: number; updatedAt: string }[];
  targetPlaceId: number;
  mode: MoveMode;
  expectedTarget: HandoffPlace;
  areaLabel?: string;
  confirmExactDisclosure: boolean;
};
export const canMoveBook = (b: UserBook) =>
  ["AVAILABLE", "HIDDEN"].includes(b.status);
export const movesStorage = (mode: MoveMode) => mode !== "HANDOFF";
export const movesHandoff = (mode: MoveMode) => mode !== "STORAGE";
export function batchCounts(books: UserBook[], mode: MoveMode) {
  return {
    public: movesHandoff(mode)
      ? books.filter((b) => b.handoffPlace?.visibility === "PUBLIC").length
      : 0,
    area: movesHandoff(mode)
      ? books.filter((b) => b.handoffPlace?.visibility === "AREA").length
      : 0,
    unset: movesHandoff(mode) ? books.filter((b) => !b.handoffPlace).length : 0,
  };
}
export function validateMoveSelection(books: UserBook[], target: SavedPlace) {
  if (
    !books.length ||
    books.length > 500 ||
    new Set(books.map((b) => b.id)).size !== books.length
  )
    throw new Error("옮길 도서를 1~500권 선택해 주세요.");
  if (books.some((b) => !canMoveBook(b)))
    throw new Error(
      "거래 중이거나 이동할 수 없는 도서가 있어요. 다시 선택해 주세요.",
    );
  if (
    target.active === false ||
    target.place.visibility !== "PUBLIC" ||
    !target.place.address?.trim()
  )
    throw new Error("사용 중인 정확한 위치를 선택해 주세요.");
}
export function validateMove(
  books: UserBook[],
  target: SavedPlace,
  mode: MoveMode,
  areaLabel: string,
) {
  validateMoveSelection(books, target);
  if (batchCounts(books, mode).area && !areaLabel.trim())
    throw new Error("대략적으로 공개할 새 지역 이름을 입력해 주세요.");
}
export function batchRequest(
  books: UserBook[],
  target: SavedPlace,
  mode: MoveMode,
  areaLabel: string,
): BatchRequest {
  validateMove(books, target, mode, areaLabel);
  if (books.some((b) => !b.updated_at))
    throw new Error(
      "도서 정보가 오래됐어요. 새로고침한 뒤 다시 선택해 주세요.",
    );
  return {
    books: books.map((b) => ({ id: b.id, updatedAt: b.updated_at! })),
    targetPlaceId: target.id,
    mode,
    expectedTarget: target.place,
    areaLabel: areaLabel.trim() || undefined,
    confirmExactDisclosure: batchCounts(books, mode).public > 0,
  };
}
export function moveDemoBooks(
  all: UserBook[],
  selected: UserBook[],
  target: SavedPlace,
  mode: MoveMode,
  areaLabel: string,
): UserBook[] {
  validateMove(selected, target, mode, areaLabel);
  if (movesStorage(mode) && target.storageLocationId == null)
    throw new Error("보관 위치 연결을 먼저 준비해 주세요.");
  const ids = new Set(selected.map((b) => b.id));
  return all.map((b) =>
    !ids.has(b.id)
      ? b
      : {
          ...b,
          ...(movesStorage(mode)
            ? {
                locationId: target.storageLocationId!,
                lat: target.place.lat,
                lon: target.place.lon,
              }
            : {}),
          ...(movesHandoff(mode)
            ? {
                handoffSourcePlaceId: target.id,
                handoffSourcePlace: target.place,
                handoffPlace: b.handoffPlace
                  ? normalizeHandoff({
                      ...target.place,
                      visibility: b.handoffPlace.visibility,
                      label:
                        b.handoffPlace.visibility === "AREA"
                          ? areaLabel.trim()
                          : target.place.label,
                      availability: b.handoffPlace.availability,
                    })
                  : b.handoffPlace,
              }
            : {}),
        },
  );
}
