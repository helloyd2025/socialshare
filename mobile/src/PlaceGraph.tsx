import React, { useMemo, useState } from "react";
import { Pressable, ScrollView, Text, View } from "react-native";
import type { Social } from "./useSocialShare";
import type { SavedPlace, UserBook } from "./types";
import {
  placeGraph,
  graphSelection,
  type GraphNode,
} from "./connectionGraphModel";
import {
  canMoveBook,
  movesStorage,
  movesHandoff,
  batchCounts,
  batchRequest,
  validateMove,
  validateMoveSelection,
  moveDemoBooks,
  type MoveMode,
} from "./bookLocationBatch";
import { Library } from "./Library";
import { SavedPlacesManager } from "./SavedPlacesManager";
import { Button, Card, Chips, Field, Heading, Sheet, colors, s } from "./ui";
import { BookDragHandle } from "./BookDragHandle";
import { useGraphDrag } from "./useGraphDrag";
const scope = (b?: UserBook) =>
  !b?.handoffPlace
    ? "공개 범위 미설정"
    : b.handoffPlace.visibility === "AREA"
      ? "대략적인 지역 공개"
      : "정확한 장소 공개";
type Phase = "browse" | "select" | "target" | "review";
type Plan = {
  books: UserBook[];
  target: SavedPlace;
  mode: MoveMode;
  areaLabel: string;
};
export function PlaceGraph({ social: x }: { social: Social }) {
  const [open, setOpen] = useState(false),
    [query, setQuery] = useState(""),
    [kind, setKind] = useState("ALL");
  const [selected, setSelected] = useState<string | null>(null),
    [picked, setPicked] = useState<number[]>([]),
    [targetId, setTargetId] = useState<number | null>(null);
  const [phase, setPhase] = useState<Phase>("browse"),
    [mode, setMode] = useState<MoveMode>("STORAGE"),
    [areaLabel, setAreaLabel] = useState(""),
    [notice, setNotice] = useState("");
  const [plan, setPlan] = useState<Plan | null>(null),
    [editBook, setEditBook] = useState<UserBook | null>(null),
    [editPlace, setEditPlace] = useState<SavedPlace | null>(null),
    [adding, setAdding] = useState(false);
  const graph = useMemo(
    () => placeGraph(x.data.inventory, x.data.savedPlaces),
    [x.data.inventory, x.data.savedPlaces],
  );
  const current = graph.nodes.find((n) => n.key === selected);
  const selectedBooks = x.data.inventory.filter((b) => picked.includes(b.id));
  const target = x.data.savedPlaces.find((p) => p.id === targetId);
  const counts = batchCounts(selectedBooks, mode);
  const preview = phase === "review" && plan;
  const display = preview
    ? {
        ...graph,
        edges: [
          ...graph.edges.filter(
            (e) =>
              !plan.books.some((b) => `book:${b.id}` === e.from) ||
              (e.kind === "storage"
                ? !movesStorage(plan.mode)
                : !movesHandoff(plan.mode)),
          ),
          ...plan.books.flatMap((b) => [
            ...(movesStorage(plan.mode)
              ? [
                  {
                    key: `book:${b.id}:storage`,
                    from: `book:${b.id}`,
                    to: `place:${plan.target.id}`,
                    kind: "storage" as const,
                  },
                ]
              : []),
            ...(movesHandoff(plan.mode)
              ? [
                  {
                    key: `book:${b.id}:handoff`,
                    from: `book:${b.id}`,
                    to: `place:${plan.target.id}`,
                    kind: "handoff" as const,
                    visibility: b.handoffPlace?.visibility,
                  },
                ]
              : []),
          ]),
        ],
      }
    : graph;
  const view = graphSelection(display, query, kind);
  const left = view.nodes.filter((n) => n.kind === "book"),
    right = view.nodes.filter((n) => n.kind !== "book");
  const selecting = phase === "select" || phase === "target";
  const nodeHeight = selecting ? 132 : 98;
  const step = selecting ? 156 : 120;
  const height = Math.max(
    220,
    Math.max(left.length, right.length) * step + (selecting ? 80 : 60),
  );
  const positions = new Map<string, { x: number; y: number }>();
  left.forEach((n, i) =>
    positions.set(n.key, { x: 12, y: (selecting ? 64 : 48) + i * step }),
  );
  right.forEach((n, i) =>
    positions.set(n.key, { x: 438, y: (selecting ? 64 : 48) + i * step }),
  );
  const related = graph.edges.filter(
    (e) => e.from === selected || e.to === selected,
  );
  const lit = new Set([selected, ...related.flatMap((e) => [e.from, e.to])]);
  const dragger = useGraphDrag({
    enabled: open && selecting && picked.length > 0 && !x.busy,
    count: picked.length,
    selectionKey: picked.join(","),
    content: { width: 656, height },
    targets: right.flatMap((node) =>
      node.place
        ? [
            {
              ...positions.get(node.key)!,
              width: 204,
              height: nodeHeight,
              place: node.place,
            },
          ]
        : [],
    ),
    onDrop: (id) => {
      const destination = x.data.savedPlaces.find((p) => p.id === id);
      if (destination) void prepareReview(destination);
    },
    onInvalid: () =>
      setNotice(
        "사용 중인 위치 노드 위에 놓아 주세요. 연결은 변경되지 않았어요.",
      ),
  });
  const graphHeight = dragger.drag?.viewport.height ?? Math.min(470, height);
  function group(node: GraphNode, which: MoveMode) {
    const keys = new Set(
      graph.edges
        .filter(
          (e) =>
            e.to === node.key &&
            (e.kind === "storage" ? movesStorage(which) : movesHandoff(which)),
        )
        .map((e) => e.from),
    );
    return x.data.inventory.filter((b) => keys.has(`book:${b.id}`));
  }
  function chooseBooks(books: UserBook[], append = false) {
    const eligible = books.filter(canMoveBook),
      ids = [
        ...new Set([...(append ? picked : []), ...eligible.map((b) => b.id)]),
      ];
    setPicked(ids.slice(0, 500));
    setNotice(
      `${Math.min(ids.length, 500)}권 선택${books.length > eligible.length ? ` · 이동할 수 없는 ${books.length - eligible.length}권 제외` : ""}${ids.length > 500 ? " · 한 번에 최대 500권" : ""}`,
    );
  }
  function begin(node?: GraphNode) {
    setPlan(null);
    setTargetId(null);
    setAreaLabel("");
    setQuery("");
    setKind("ALL");
    setPhase("select");
    setNotice("");
    if (node?.place) {
      const next: MoveMode =
        kind === "handoff" || !group(node, "STORAGE").length
          ? "HANDOFF"
          : "STORAGE";
      setMode(next);
      chooseBooks(group(node, next));
    } else {
      setMode("STORAGE");
      setPicked(node?.book && canMoveBook(node.book) ? [node.book.id] : []);
    }
  }
  function click(node: GraphNode) {
    if (Date.now() < dragger.ignoreClickUntil.current || dragger.drag) return;
    if (phase === "browse") {
      setSelected(node.key);
      return;
    }
    if (phase === "select") {
      if (node.book && canMoveBook(node.book)) {
        setPicked((old) =>
          old.includes(node.book!.id)
            ? old.filter((id) => id !== node.book!.id)
            : old.length < 500
              ? [...old, node.book!.id]
              : old,
        );
        setNotice("");
      } else if (node.place) chooseBooks(group(node, mode), true);
    } else if (
      phase === "target" &&
      node.place?.active !== false &&
      node.place?.place.visibility === "PUBLIC"
    )
      setTargetId(node.place.id);
  }
  function cancel() {
    setPhase("browse");
    setPicked([]);
    setTargetId(null);
    setPlan(null);
    setNotice("");
  }
  async function prepareReview(destination: SavedPlace) {
    await x.run(async () => {
      if (selectedBooks.length !== picked.length)
        throw new Error(
          "선택한 도서 정보가 바뀌었어요. 새로고침한 뒤 다시 선택해 주세요.",
        );
      validateMoveSelection(selectedBooks, destination);
      setTargetId(destination.id);
      setPlan({
        books: selectedBooks,
        target: destination,
        mode,
        areaLabel: areaLabel.trim(),
      });
      setPhase("review");
      setKind("ALL");
      setQuery("");
    });
  }
  async function review() {
    if (target) await prepareReview(target);
  }
  async function apply() {
    await x.run(
      async () => {
        if (!plan) return;
        validateMove(plan.books, plan.target, plan.mode, plan.areaLabel);
        if (x.mode === "live")
          await x.api.moveBookLocations(
            batchRequest(plan.books, plan.target, plan.mode, plan.areaLabel),
          );
        else {
          let destination = plan.target;
          if (movesStorage(plan.mode)) {
            const storage = await x.resolveStoragePlace(destination.id);
            destination = { ...destination, storageLocationId: storage.id };
          }
          const dest = destination;
          x.setData((d) => ({
            ...d,
            inventory: moveDemoBooks(
              d.inventory,
              plan.books,
              dest,
              plan.mode,
              plan.areaLabel,
            ),
          }));
        }
        await x.load();
        setSelected(`place:${plan.target.id}`);
        cancel();
      },
      `${plan?.books.length ?? 0}권의 위치 연결을 변경했습니다.`,
    );
  }
  const modeTitle =
    mode === "STORAGE"
      ? "보관 위치"
      : mode === "HANDOFF"
        ? "거래 위치"
        : "보관·거래 위치";
  return (
    <View style={s.section}>
      <Heading
        title="도서·위치 연결"
        sub="책을 여러 권 선택해 위치를 한 번에 옮기세요."
      />
      <Card>
        <Button
          secondary
          icon="git-network-outline"
          onPress={() => setOpen((v) => !v)}
        >
          {open ? "연결 그래프 닫기" : "연결 그래프 열기"}
        </Button>
        {open && (
          <>
            {phase === "browse" ? (
              <>
                <View
                  style={[
                    s.row,
                    { flexWrap: "wrap", justifyContent: "space-between" },
                  ]}
                >
                  <Text style={s.body}>
                    {x.data.inventory.length}권 · 내 위치{" "}
                    {x.data.savedPlaces.length}개
                  </Text>
                  <Button secondary onPress={() => begin()}>
                    여러 책 위치 변경
                  </Button>
                </View>
                <Field
                  label="도서·위치 검색"
                  value={query}
                  onChangeText={setQuery}
                  placeholder="도서 제목 또는 위치 이름"
                />
                <Chips
                  value={kind}
                  onChange={setKind}
                  values={[
                    { key: "ALL", title: "모든 연결" },
                    { key: "storage", title: "보관 위치" },
                    { key: "handoff", title: "거래 위치" },
                  ]}
                />
                {current && (
                  <View
                    style={{
                      gap: 8,
                      padding: 12,
                      backgroundColor: colors.pale,
                      borderRadius: 12,
                    }}
                  >
                    <Text numberOfLines={1} style={s.title}>
                      {current.label}
                      {current.book ? ` · ${scope(current.book)}` : ""}
                    </Text>
                    <View style={[s.row, { flexWrap: "wrap" }]}>
                      {current.kind !== "snapshot" && (
                        <Button
                          secondary
                          disabled={
                            x.busy ||
                            (!!current.book && !canMoveBook(current.book))
                          }
                          onPress={() =>
                            current.book
                              ? setEditBook(current.book)
                              : setEditPlace(current.place!)
                          }
                        >
                          {current.book ? "도서 수정" : "위치 수정"}
                        </Button>
                      )}
                      <Button
                        secondary
                        disabled={x.busy}
                        onPress={() =>
                          begin(
                            current.kind === "snapshot"
                              ? graph.nodes.find(
                                  (n) =>
                                    n.key ===
                                    `book:${current.key.split(":")[1]}`,
                                )
                              : current,
                          )
                        }
                      >
                        {current.place ? "연결된 책 선택" : "이 책 위치 변경"}
                      </Button>
                    </View>
                  </View>
                )}
              </>
            ) : (
              <View
                style={{
                  gap: 12,
                  padding: 12,
                  backgroundColor: colors.pale,
                  borderRadius: 12,
                }}
              >
                <View style={[s.row, { justifyContent: "space-between" }]}>
                  <Text style={s.title}>
                    {phase === "select"
                      ? "1. 옮길 책 선택"
                      : phase === "target"
                        ? "2. 새 위치 선택"
                        : "3. 변경 내용 확인"}
                  </Text>
                  <Button secondary disabled={x.busy} onPress={cancel}>
                    취소
                  </Button>
                </View>
                {phase === "select" && (
                  <>
                    <Chips
                      value={mode}
                      onChange={(v) => setMode(v as MoveMode)}
                      values={[
                        { key: "STORAGE", title: "보관만" },
                        { key: "HANDOFF", title: "거래만" },
                        { key: "BOTH", title: "보관·거래 함께" },
                      ]}
                    />
                    <Text style={s.body}>
                      {picked.length}권 선택 · {modeTitle} 변경
                    </Text>
                    <Text style={s.muted}>
                      책을 선택한 뒤 선택한 책의 손잡이를 끌어 새 위치에
                      놓으세요. 위치를 누르면 연결된 책을 함께 선택할 수 있어요.
                    </Text>
                    <View style={[s.row, { flexWrap: "wrap" }]}>
                      <Button
                        secondary
                        onPress={() => chooseBooks(x.data.inventory)}
                      >
                        이동 가능한 책 전체
                      </Button>
                      <Button
                        secondary
                        onPress={() => {
                          setPicked([]);
                          setNotice("");
                        }}
                      >
                        선택 해제
                      </Button>
                      <Button
                        disabled={!picked.length || x.busy}
                        onPress={() => {
                          setPhase("target");
                          setQuery("");
                          setKind("ALL");
                        }}
                      >
                        새 위치 선택
                      </Button>
                    </View>
                    {!!notice && <Text style={s.muted}>{notice}</Text>}
                  </>
                )}
                {phase === "target" && (
                  <>
                    {!!notice && <Text style={s.muted}>{notice}</Text>}
                    <Text style={s.body}>
                      {picked.length}권의 {modeTitle} →{" "}
                      {target?.place.label ??
                        "아래 그래프에서 새 위치를 누르세요"}
                    </Text>
                    {!!target && (
                      <Text style={s.muted}>{target.place.address}</Text>
                    )}
                    {counts.area > 0 && (
                      <Field
                        label="대략적으로 공개할 지역 이름"
                        value={areaLabel}
                        onChangeText={setAreaLabel}
                        maxLength={120}
                        placeholder="예: 성수동 일대 (상세 장소 제외)"
                      />
                    )}
                    <View style={[s.row, { flexWrap: "wrap" }]}>
                      <Button secondary onPress={() => setPhase("select")}>
                        책 다시 선택
                      </Button>
                      <Button secondary onPress={() => setAdding(true)}>
                        새 위치 추가
                      </Button>
                      <Button disabled={!target || x.busy} onPress={review}>
                        적용 내용 확인
                      </Button>
                    </View>
                  </>
                )}
                {phase === "review" && plan && (
                  <Text style={s.body}>
                    {plan.books.length}권 → {plan.target.place.label} · 적용 전
                    확인 중
                  </Text>
                )}
                {!!x.error && (
                  <>
                    <Text
                      accessibilityRole="alert"
                      style={{ color: colors.red }}
                    >
                      {x.error}
                    </Text>
                    <Button
                      secondary
                      disabled={x.busy}
                      onPress={() =>
                        x.run(async () => {
                          await x.load();
                          setPlan(null);
                          setPhase("select");
                        })
                      }
                    >
                      새로고침 후 다시 선택
                    </Button>
                  </>
                )}
              </View>
            )}
            <View style={[s.row, { flexWrap: "wrap" }]}>
              <Text style={{ color: colors.green }}>━ 보관 위치</Text>
              <Text style={{ color: colors.orange }}>┄ 거래 위치</Text>
              <Text style={s.muted}>본인만 보는 그래프</Text>
            </View>
            <Text style={s.muted}>
              좌우·위아래로 밀어 보세요. 끄는 중에는 가장자리에서 자동 이동해요.
            </Text>
            {!view.nodes.length ? (
              <Text style={s.muted}>표시할 도서나 위치가 없어요.</Text>
            ) : (
              <View
                ref={dragger.viewportRef}
                collapsable={false}
                style={{
                  height: Math.min(470, height) + 2,
                  borderWidth: 1,
                  borderColor: colors.line,
                  borderRadius: 16,
                  backgroundColor: colors.bg,
                  overflow: "hidden",
                }}
              >
                {selecting && picked.length > 0 && !x.busy && (
                  <View
                    style={{
                      position: "absolute",
                      left: 4,
                      top: 4,
                      width: 188,
                      zIndex: 30,
                      opacity: dragger.drag ? 0 : 1,
                    }}
                  >
                    <BookDragHandle
                      bundle
                      count={picked.length}
                      onBegin={dragger.begin}
                      onMove={dragger.move}
                      onEnd={dragger.end}
                      onCancel={dragger.cancel}
                      onChoose={() => setPhase("target")}
                    />
                  </View>
                )}
                <ScrollView
                  ref={dragger.xScrollRef}
                  style={{ height: graphHeight, flexGrow: 0 }}
                  horizontal
                  nestedScrollEnabled
                  scrollEnabled={!dragger.drag}
                  onScroll={(e) =>
                    dragger.onScrollX(e.nativeEvent.contentOffset.x)
                  }
                  scrollEventThrottle={16}
                >
                  <ScrollView
                    ref={dragger.yScrollRef}
                    nestedScrollEnabled
                    scrollEnabled={!dragger.drag}
                    onScroll={(e) =>
                      dragger.onScrollY(e.nativeEvent.contentOffset.y)
                    }
                    scrollEventThrottle={16}
                    style={{ height: graphHeight, width: 656 }}
                    contentContainerStyle={{ width: 656, height }}
                  >
                    <View style={{ width: 656, height }}>
                      <Text
                        style={{
                          position: "absolute",
                          left: 16,
                          top: 14,
                          color: colors.green,
                          fontWeight: "700",
                        }}
                      >
                        내 도서{" "}
                        {phase !== "browse" ? `· ${picked.length}권 선택` : ""}
                      </Text>
                      <Text
                        style={{
                          position: "absolute",
                          left: 442,
                          top: 14,
                          color: colors.green,
                          fontWeight: "700",
                        }}
                      >
                        내 위치 {phase === "target" ? "· 새 위치 선택" : ""}
                      </Text>
                      <View
                        pointerEvents="none"
                        accessibilityElementsHidden
                        importantForAccessibility="no-hide-descendants"
                        style={{ position: "absolute", inset: 0 }}
                      >
                        {view.edges.map((edge) => {
                          const a = positions.get(edge.from),
                            b = positions.get(edge.to);
                          if (!a || !b) return null;
                          const x1 = a.x + 204,
                            y1 = a.y + (edge.kind === "storage" ? 32 : 66),
                            x2 = b.x,
                            y2 = b.y + 48,
                            length = Math.hypot(x2 - x1, y2 - y1),
                            angle =
                              (Math.atan2(y2 - y1, x2 - x1) * 180) / Math.PI;
                          const strong =
                            phase === "browse"
                              ? !selected ||
                                edge.from === selected ||
                                edge.to === selected
                              : picked.some((id) => `book:${id}` === edge.from);
                          return (
                            <View
                              key={edge.key}
                              style={{
                                position: "absolute",
                                left: (x1 + x2 - length) / 2,
                                top: (y1 + y2) / 2,
                                width: length,
                                borderTopWidth: 2,
                                borderStyle:
                                  edge.kind === "storage" ? "solid" : "dashed",
                                borderColor:
                                  edge.kind === "storage"
                                    ? colors.green
                                    : colors.orange,
                                opacity: strong ? 0.85 : 0.15,
                                transform: [{ rotate: `${angle}deg` }],
                              }}
                            />
                          );
                        })}
                      </View>
                      {view.nodes.map((node) => {
                        const pos = positions.get(node.key)!,
                          chosen =
                            phase === "browse"
                              ? selected === node.key
                              : node.book
                                ? picked.includes(node.book.id)
                                : targetId === node.place?.id;
                        const disabled =
                          phase === "review" ||
                          (phase === "select" &&
                            !!node.book &&
                            !canMoveBook(node.book)) ||
                          (phase === "target" &&
                            (!node.place ||
                              node.place.active === false ||
                              node.place.place.visibility !== "PUBLIC"));
                        return (
                          <View
                            key={node.key}
                            style={{
                              position: "absolute",
                              left: pos.x,
                              top: pos.y,
                              width: 204,
                              height: nodeHeight,
                              borderRadius: 14,
                              borderWidth:
                                dragger.drag?.hover != null &&
                                dragger.drag.hover === node.place?.id
                                  ? 3
                                  : chosen
                                    ? 2
                                    : 1,
                              borderColor:
                                dragger.drag?.hover != null &&
                                dragger.drag.hover === node.place?.id
                                  ? colors.orange
                                  : chosen
                                    ? colors.green
                                    : colors.line,
                              backgroundColor: chosen
                                ? colors.pale
                                : colors.paper,
                              opacity:
                                phase === "browse" &&
                                selected &&
                                !lit.has(node.key)
                                  ? 0.5
                                  : disabled && !chosen && phase !== "review"
                                    ? 0.45
                                    : 1,
                            }}
                          >
                            <Pressable
                              accessibilityRole="button"
                              accessibilityLabel={`${node.kind === "book" ? "도서" : "위치"} ${node.label} ${phase === "browse" ? "연결 보기" : "선택"}`}
                              accessibilityState={{
                                selected: chosen,
                                disabled,
                              }}
                              disabled={disabled || x.busy}
                              onPress={() => click(node)}
                              style={{ flex: 1, padding: 12, gap: 5 }}
                            >
                              <Text
                                numberOfLines={1}
                                style={{
                                  color: colors.ink,
                                  fontWeight: "700",
                                  fontSize: 15,
                                }}
                              >
                                {chosen && phase !== "browse" ? "✓ " : ""}
                                {node.label}
                              </Text>
                              <Text
                                numberOfLines={2}
                                style={{ fontSize: 12, color: colors.muted }}
                              >
                                {node.book
                                  ? `${!canMoveBook(node.book) ? "이동 불가 · " : ""}${scope(node.book)}`
                                  : node.place
                                    ? node.place.place.visibility === "AREA"
                                      ? "위치 다시 지정 필요"
                                      : node.place.active === false
                                        ? "비활성"
                                        : "정확한 원본 · 본인만 확인"
                                    : "이전 공개 설정 · 원본 재선택"}
                              </Text>
                            </Pressable>
                            {selecting &&
                              node.book &&
                              picked.includes(node.book.id) &&
                              canMoveBook(node.book) &&
                              !x.busy && (
                                <BookDragHandle
                                  count={picked.length}
                                  onBegin={dragger.begin}
                                  onMove={dragger.move}
                                  onEnd={dragger.end}
                                  onCancel={dragger.cancel}
                                  onChoose={() => setPhase("target")}
                                />
                              )}
                          </View>
                        );
                      })}
                    </View>
                  </ScrollView>
                </ScrollView>
                {dragger.drag && (
                  <View
                    pointerEvents="none"
                    accessibilityElementsHidden
                    style={{
                      position: "absolute",
                      zIndex: 100,
                      left: Math.max(
                        4,
                        Math.min(
                          dragger.drag.viewport.width - 154,
                          dragger.drag.pointer.x - dragger.drag.viewport.x - 75,
                        ),
                      ),
                      top: Math.max(
                        dragger.drag.clip.y - dragger.drag.viewport.y + 4,
                        Math.min(
                          dragger.drag.clip.y +
                            dragger.drag.clip.height -
                            dragger.drag.viewport.y -
                            52,
                          dragger.drag.pointer.y - dragger.drag.viewport.y - 52,
                        ),
                      ),
                      width: 150,
                      padding: 8,
                      borderRadius: 10,
                      backgroundColor: colors.green,
                    }}
                  >
                    <Text style={{ color: "white", fontWeight: "700" }}>
                      {dragger.drag.count}권 이동
                    </Text>
                    <Text
                      numberOfLines={1}
                      style={{ color: "white", fontSize: 11 }}
                    >
                      {x.data.savedPlaces.find(
                        (p) => p.id === dragger.drag!.hover,
                      )?.place.label ?? "위치 노드에 놓으세요"}
                    </Text>
                  </View>
                )}
              </View>
            )}
          </>
        )}
      </Card>
      {phase === "review" && plan && (
        <Sheet
          title="위치 변경 확인"
          busy={x.busy}
          onClose={() => {
            setPlan(null);
            setPhase("select");
          }}
        >
          <Text style={s.title}>
            {plan.books.length}권의 {modeTitle} → {plan.target.place.label}
          </Text>
          <Text style={s.body}>{plan.target.place.address}</Text>
          <Text style={s.muted}>
            아직 저장되지 않았어요. 아래 도서별 공개 범위를 확인한 뒤 적용해
            주세요.
          </Text>
          {!movesHandoff(plan.mode) && (
            <Text style={s.muted}>
              보관 위치만 바뀌며, 공개 거래 위치와 공개 범위는 유지됩니다.
            </Text>
          )}
          {batchCounts(plan.books, plan.mode).public > 0 && (
            <Text style={{ ...s.body, color: colors.orange }}>
              정확 공개 도서는 새 주소가 바로 공개됩니다.
            </Text>
          )}
          {batchCounts(plan.books, plan.mode).area > 0 && (
            <Field
              label="대략적으로 공개할 지역 이름"
              value={plan.areaLabel}
              onChangeText={(value) => {
                setAreaLabel(value);
                setPlan((old) => (old ? { ...old, areaLabel: value } : old));
              }}
              maxLength={120}
              placeholder="예: 성수동 일대 (상세 장소 제외)"
            />
          )}
          <View style={{ gap: 10 }}>
            {plan.books.map((book) => (
              <View
                key={book.id}
                style={{
                  paddingVertical: 10,
                  borderBottomWidth: 1,
                  borderColor: colors.line,
                  gap: 4,
                }}
              >
                <Text style={s.title}>{book.title}</Text>
                <Text style={s.body}>{scope(book)} · 유지</Text>
              </View>
            ))}
          </View>
          {!!x.error && (
            <Text accessibilityRole="alert" style={{ color: colors.red }}>
              {x.error}
            </Text>
          )}
          <Button
            disabled={
              x.busy ||
              (batchCounts(plan.books, plan.mode).area > 0 &&
                !plan.areaLabel.trim())
            }
            onPress={apply}
          >
            {plan.books.length}권 위치 변경 적용
          </Button>
          <Button
            secondary
            disabled={x.busy}
            onPress={() => {
              setPlan(null);
              setPhase("select");
            }}
          >
            적용하지 않고 돌아가기
          </Button>
        </Sheet>
      )}
      {editBook && (
        <Library
          social={x}
          editorOnly
          initialEdit={editBook}
          onEditorClose={() => setEditBook(null)}
          onRegister={() => {}}
        />
      )}
      {(editPlace || adding) && (
        <SavedPlacesManager
          social={x}
          editorOnly
          initialEdit={editPlace ?? undefined}
          startAdding={adding}
          onSaved={(p) => {
            if (adding) setTargetId(p.id);
          }}
          onEditorClose={() => {
            setEditPlace(null);
            setAdding(false);
          }}
        />
      )}
    </View>
  );
}
