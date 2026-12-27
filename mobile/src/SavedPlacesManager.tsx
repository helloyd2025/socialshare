import React, { useEffect, useState } from "react";
import { Text, View } from "react-native";
import type { Social } from "./useSocialShare";
import type { HandoffPlace, SavedPlace } from "./types";
import { HandoffEditor } from "./HandoffEditor";
import { Badge, Button, Card, Chips, Heading, Sheet, s } from "./ui";

export function SavedPlacesManager({
  social: x,
  initialEdit,
  editorOnly = false,
  onEditorClose,
  startAdding = false,
  onSaved,
}: {
  social: Social;
  initialEdit?: SavedPlace;
  editorOnly?: boolean;
  onEditorClose?: () => void;
  startAdding?: boolean;
  onSaved?: (place: SavedPlace) => void;
}) {
  const [open, setOpen] = useState(false),
    [edit, setEdit] = useState<SavedPlace | null>(null),
    [place, setPlace] = useState<HandoffPlace | null>(null),
    [active, setActive] = useState("true"),
    [busy, setBusy] = useState(false),
    [map, setMap] = useState(false),
    [deleting, setDeleting] = useState(false);
  function usage(p: SavedPlace): SavedPlace {
    if (x.mode !== "demo") return p;
    const books = p.storageLocationId
      ? x.data.inventory.filter((b) => b.locationId === p.storageLocationId)
      : [];
    const related = x.data.inventory.filter((b) =>
      b.handoffSourcePlaceId != null
        ? b.handoffSourcePlaceId === p.id
        : b.handoffSourcePlace &&
          b.handoffSourcePlace.lat === p.place.lat &&
          b.handoffSourcePlace.lon === p.place.lon &&
          b.handoffSourcePlace.address === p.place.address,
    );
    return {
      ...p,
      storedBookCount: books.length,
      referenced: books.length > 0 || related.length > 0,
      locked: [...books, ...related].some(
        (b) => !["AVAILABLE", "HIDDEN"].includes(b.status),
      ),
    };
  }
  function show(p?: SavedPlace) {
    setEdit(p ? usage(p) : null);
    setPlace(p?.place ?? null);
    setActive(p?.active === false ? "false" : "true");
    setDeleting(false);
    setOpen(true);
  }
  useEffect(() => {
    if (initialEdit) show(initialEdit);
    else if (startAdding) show();
  }, [initialEdit?.id, startAdding]);
  function closeEditor() {
    setOpen(false);
    onEditorClose?.();
  }
  async function save() {
    await x.run(async () => {
      if (!place) throw new Error("이름과 위치를 입력해 주세요.");
      const saved = await x.rememberPlace(place, edit?.id, active === "true");
      await x.load();
      onSaved?.(saved);
      closeEditor();
    }, "내 위치를 저장했습니다.");
  }
  async function remove() {
    await x.run(async () => {
      if (!edit) return;
      if (edit.referenced)
        throw new Error("책이나 거래에 연결된 위치는 삭제할 수 없어요.");
      if (x.mode === "live") await x.api.deleteSavedPlace(edit.id);
      x.setData((d) => ({
        ...d,
        savedPlaces: d.savedPlaces.filter((p) => p.id !== edit.id),
        places: d.places.filter((p) => p.id !== edit.storageLocationId),
      }));
      closeEditor();
    }, "내 위치를 삭제했습니다.");
  }
  return (
    <View style={editorOnly ? undefined : s.section}>
      {!editorOnly && (
        <>
          <Heading
            title="내 위치"
            right={
              <Button secondary icon="add" onPress={() => show()}>
                추가
              </Button>
            }
          />
          <Text style={s.muted}>
            보관·거래·검색에 쓸 위치를 한곳에서 관리해요. 이 목록은 본인만 볼 수
            있고, 정확한 주소·좌표로 저장돼요. 공개 범위는 책에서 정해요.
          </Text>
          {x.data.savedPlaces.map((original) => {
            const p = usage(original);
            return (
              <Card key={p.id}>
                <View style={s.row}>
                  <Text style={[s.title, { flex: 1 }]}>{p.place.label}</Text>
                  <Badge>
                    {p.place.visibility === "AREA"
                      ? "위치 다시 지정 필요"
                      : p.active === false
                        ? "비활성"
                        : "사용 중"}
                  </Badge>
                </View>
                <Text style={s.muted}>
                  {p.place.visibility === "AREA"
                    ? "기존 지역 정보예요. 정확한 위치를 다시 선택해 주세요."
                    : p.place.address}
                </Text>
                <Text style={s.body}>
                  {p.storedBookCount
                    ? `책 ${p.storedBookCount}권 보관 중`
                    : p.place.visibility === "AREA"
                      ? "다시 지정한 후 사용할 수 있어요"
                      : "보관·거래·검색에 사용"}
                </Text>
                {p.locked && (
                  <Text style={s.muted}>거래 진행 중 · 수정 잠금</Text>
                )}
                <Button secondary onPress={() => show(p)}>
                  {p.locked ? "위치 확인" : "위치 관리"}
                </Button>
              </Card>
            );
          })}
          {!x.data.savedPlaces.length && (
            <Text style={s.muted}>
              자주 쓸 위치를 추가해 주세요. 다른 화면에서 저장한 위치도 여기에
              모여요.
            </Text>
          )}
        </>
      )}
      {open && (
        <Sheet
          title={edit ? "내 위치 관리" : "내 위치 추가"}
          busy={x.busy || busy}
          onClose={closeEditor}
        >
          {edit?.storageLocationId && (
            <Text style={s.muted}>
              이 위치를 보관 장소로 사용하는 책에도 주소·좌표 변경이 반영돼요.
              이미 제안하거나 확정한 거래 장소는 바뀌지 않아요.
            </Text>
          )}
          {edit?.locked && (
            <Text style={s.body}>
              거래 중인 책이 연결되어 있어 지금은 수정할 수 없어요.
            </Text>
          )}
          {edit?.referenced && (
            <Text style={s.muted}>
              책·거래에 연결된 위치는 삭제할 수 없어요.
            </Text>
          )}
          <HandoffEditor
            privateList
            social={x}
            initial={edit?.place}
            onChange={setPlace}
            disabled={x.busy || edit?.locked}
            onBusyChange={setBusy}
            onMapOpenChange={setMap}
          />
          <Chips
            disabled={x.busy || edit?.locked}
            value={active}
            onChange={setActive}
            values={[
              { key: "true", title: "사용" },
              { key: "false", title: "비활성" },
            ]}
          />
          {active === "false" && (
            <Text style={s.muted}>
              새 위치 선택에서 숨겨지며, 이 위치에 보관한 책은 주변 검색에
              표시되지 않을 수 있어요.
            </Text>
          )}
          <Button
            disabled={x.busy || busy || map || edit?.locked}
            onPress={save}
          >
            위치 저장
          </Button>
          {edit &&
            !edit.referenced &&
            (deleting ? (
              <Card>
                <Text style={s.body}>
                  내 위치에서 삭제할까요? 기존 거래의 약속 장소는 유지됩니다.
                </Text>
                <Button
                  danger
                  disabled={x.busy || busy || map}
                  onPress={remove}
                >
                  위치 삭제 확인
                </Button>
              </Card>
            ) : (
              <Button
                secondary
                disabled={x.busy || busy || map}
                onPress={() => setDeleting(true)}
              >
                위치 삭제
              </Button>
            ))}
          {!!x.error && <Text style={s.muted}>{x.error}</Text>}
        </Sheet>
      )}
    </View>
  );
}
