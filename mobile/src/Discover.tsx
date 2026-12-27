import React, { useRef, useState } from "react";
import { Pressable, Text, TextInput, View } from "react-native";
import type { Social } from "./useSocialShare";
import type { Book, Nearby, HandoffPlace } from "./types";
import { demoBooks, demoNearby } from "./demo";
import {
  Badge,
  Button,
  Card,
  Chips,
  colors,
  Cover,
  Empty,
  Field,
  Heading,
  Icon,
  s,
  Sheet,
} from "./ui";
import { LocationPreview } from "./LocationPreview";
import { LocationSelector } from "./LocationSelector";
import { SavedPlacePicker } from "./SavedPlacePicker";
import { StoragePlacePicker } from "./StoragePlacePicker";
import type { Point } from "./locationModel";

export function Discover({
  social: x,
  openRegister,
}: {
  social: Social;
  openRegister: () => void;
}) {
  const [query, setQuery] = useState("");
  const [field, setField] = useState("title");
  const [results, setResults] = useState<Book[] | null>(null);
  const [selected, setSelected] = useState<Book | null>(null);
  const [nearby, setNearby] = useState<Nearby[] | null>(null);
  const [point, setPoint] = useState<Point | null>(null);
  const [locationBusy, setLocationBusy] = useState(false);
  const [mapOpen, setMapOpen] = useState(false);
  const [searchPlaceId, setSearchPlaceId] = useState("");
  const [searchAddress, setSearchAddress] = useState("");
  const [searchLabel, setSearchLabel] = useState("");
  const [storageEditing, setStorageEditing] = useState(false);
  const [placeId, setPlaceId] = useState("");
  const [comment, setComment] = useState("");
  const [filter, setFilter] = useState("ALL");
  const [preview, setPreview] = useState<string | null>(null);
  const [detailError, setDetailError] = useState("");
  const requestKey = useRef(0);
  const [searched, setSearched] = useState(false);
  async function search() {
    await x.run(async () => {
      if (!query.trim()) throw new Error("검색어를 입력해 주세요.");
      setSearched(true);
      if (x.mode === "demo")
        setResults(
          demoBooks.filter((b) =>
            String(b[field as keyof Book] ?? b.title)
              .toLowerCase()
              .includes(query.trim().toLowerCase()),
          ),
        );
      else {
        if (!x.token) throw new Error("내 정보에서 API에 로그인해 주세요.");
        try {
          setResults(await x.api.search(query.trim(), field));
        } catch (e) {
          setResults([]);
          throw e;
        }
      }
    });
  }
  function select(book: Book) {
    requestKey.current++;
    setSelected(book);
    setNearby(null);
    setDetailError("");
    const place = x.data.places.find((p) => p.is_active);
    setPlaceId(place ? String(place.id) : "");
    setSearchPlaceId(place ? String(place.id) : "");
    setPoint(place ? { lat: place.lat, lon: place.lon } : null);
    setSearchLabel("");
    setSearchAddress("");
  }
  async function findNearby() {
    const key = requestKey.current;
    setDetailError("");
    try {
      if (!selected) return;
      if (!point)
        throw new Error(
          "현재 위치, 지도 또는 저장된 장소에서 검색 기준 위치를 선택해 주세요.",
        );
      const pos = point;
      if (!searchPlaceId) {
        await x.rememberPlace({
          visibility: "PUBLIC",
          label: searchLabel.trim() || "검색 기준 위치",
          address: searchAddress.trim() || "지도에서 선택한 위치",
          ...pos,
        });
      }
      const list =
        x.mode === "demo"
          ? demoNearby(selected.isbn13)
          : await x.api.nearby(selected.isbn13, pos.lat, pos.lon);
      if (key === requestKey.current) setNearby(list);
    } catch (e) {
      setDetailError((e as Error).message);
    }
  }
  async function request(item: Nearby) {
    await x.run(async () => {
      if (!item.userBookId) return;
      const userBookId = item.userBookId;
      if (
        item.shareType === "GIVEAWAY" &&
        !x.data.places.some((p) => p.id === Number(placeId) && p.is_active)
      )
        throw new Error("나눔 받을 책을 보관할 활성 장소를 선택해 주세요.");
      if (x.mode === "demo") {
        const existing =
          item.shareType === "GIVEAWAY"
            ? x.data.giveaways
            : x.data.applications;
        if (
          existing.some(
            (t) => t.userBookId === userBookId && t.status === "REQUESTED",
          )
        )
          throw new Error("이미 신청한 책입니다. 거래 탭에서 확인해 주세요.");
        const t = {
          id: Date.now(),
          userBookId: item.userBookId,
          status: "REQUESTED",
          expiresAt: new Date(Date.now() + 72 * 3600000).toISOString(),
        };
        x.setData((d) =>
          item.shareType === "GIVEAWAY"
            ? {
                ...d,
                giveaways: [
                  { ...t, giverId: 2, receiverId: 1 },
                  ...d.giveaways,
                ],
              }
            : {
                ...d,
                applications: [
                  { ...t, ownerId: 2, applicantId: 1 },
                  ...d.applications,
                ],
              },
        );
      } else {
        if (item.shareType === "GIVEAWAY")
          await x.api.requestGiveaway(
            item.userBookId,
            Number(placeId),
            comment,
          );
        else
          await x.api.loanAction(
            item.userBookId,
            "REQUEST_LOAN",
            undefined,
            comment,
          );
        await x.load();
      }
      if (selected)
        x.setBookTitles((old) => ({ ...old, [userBookId]: selected.title }));
      setSelected(null);
    }, "신청을 보냈습니다. 거래 탭에서 진행 상황을 확인하세요.");
  }
  const books = results ?? (x.mode === "demo" ? demoBooks : []);
  return (
    <>
      <View
        style={{
          backgroundColor: colors.green,
          borderRadius: 24,
          padding: 28,
          minHeight: 220,
          overflow: "hidden",
          justifyContent: "space-between",
        }}
      >
        <View
          style={{
            position: "absolute",
            width: 230,
            height: 230,
            borderRadius: 115,
            borderWidth: 35,
            borderColor: "#476254",
            right: -90,
            bottom: -95,
          }}
        />
        <Text
          style={{
            color: "#C8D6BC",
            fontSize: 11,
            letterSpacing: 3,
            fontWeight: "600",
          }}
        >
          A BOOK, A NEW CONNECTION
        </Text>
        <Text
          style={{
            color: "#FFFDF1",
            fontSize: 30,
            fontWeight: "600",
            lineHeight: 42,
            marginVertical: 15,
          }}
        >
          다 읽은 책에서{"\n"}새로운 이야기가 시작돼요.
        </Text>
        <Text style={{ color: "#D0DCCB", fontSize: 13, lineHeight: 21 }}>
          가까운 이웃과 책을 빌리고 나누는 작은 책장
        </Text>
        <Pressable
          accessibilityRole="button"
          onPress={openRegister}
          style={[s.row, { marginTop: 18, alignSelf: "flex-start" }]}
        >
          <Text style={{ color: "white", fontSize: 13, fontWeight: "600" }}>
            내 책 나누기
          </Text>
          <Icon name="arrow-forward" size={17} color="white" />
        </Pressable>
      </View>
      <View style={[s.section, { gap: 12 }]}>
        <View
          style={[
            s.row,
            s.input,
            { paddingVertical: 4, paddingRight: 4, backgroundColor: "white" },
          ]}
        >
          <Icon name="search-outline" color={colors.muted} />
          <TextInput
            accessibilityLabel="도서 검색어"
            placeholder="어떤 책을 찾고 있나요?"
            placeholderTextColor={colors.muted}
            value={query}
            onChangeText={setQuery}
            onSubmitEditing={search}
            returnKeyType="search"
            style={{
              flex: 1,
              minWidth: 0,
              height: 44,
              fontSize: 15,
              color: colors.ink,
            }}
          />
          <Button disabled={x.busy} onPress={search}>
            검색
          </Button>
        </View>
        <Chips
          values={[
            { key: "title", title: "제목" },
            { key: "author", title: "저자" },
            { key: "isbn13", title: "ISBN" },
          ]}
          value={field}
          onChange={setField}
        />
      </View>
      <View style={s.section}>
        <Heading
          title={searched ? "검색한 책" : "우리 동네 책장"}
          sub={
            x.mode === "demo"
              ? "데모 도서 · 책을 눌러 대여와 나눔을 체험하세요"
              : "제목, 저자 또는 ISBN으로 책을 검색하세요"
          }
          right={<Icon name="leaf-outline" color={colors.green} />}
        />
        {books.length === 0 ? (
          <Empty
            title={
              searched ? "검색된 책이 없어요" : "읽고 싶은 책을 찾아보세요"
            }
            detail={
              searched
                ? "다른 검색어로 다시 찾아보세요."
                : "검색 후 책을 선택하면 주변 공유 장소를 확인할 수 있어요."
            }
          />
        ) : (
          <View style={{ flexDirection: "row", flexWrap: "wrap", gap: 16 }}>
            {books.map((b) => (
              <Pressable
                key={b.isbn13}
                onPress={() => select(b)}
                accessibilityRole="button"
                accessibilityLabel={`${b.title} 상세 보기`}
                style={{
                  flexGrow: 1,
                  flexBasis: 145,
                  maxWidth: 220,
                  backgroundColor: "#EFEEE7",
                  borderRadius: 16,
                  padding: 16,
                  gap: 10,
                  alignItems: "center",
                }}
              >
                <Cover book={b} />
                <View style={{ alignSelf: "stretch", gap: 5 }}>
                  <Text numberOfLines={1} style={s.title}>
                    {b.title}
                  </Text>
                  <Text numberOfLines={1} style={s.muted}>
                    {b.author}
                  </Text>
                </View>
              </Pressable>
            ))}
          </View>
        )}
      </View>
      <Card
        style={{ marginTop: 24, backgroundColor: "#EFECE1", borderWidth: 0 }}
      >
        <View style={s.row}>
          <Icon name="location-outline" color={colors.green} />
          <View style={{ flex: 1 }}>
            <Text style={s.title}>가까이에서, 편안하게</Text>
            <Text style={s.muted}>
              개인 도서는 정확한 장소 또는 대략적인 지역을 보고 이동 거리를
              판단해 보세요.
              {"\n"}도서관은 공개 주소와 길찾기를 제공해요.
            </Text>
          </View>
        </View>
      </Card>
      {selected && (
        <Sheet
          title="책 상세"
          busy={x.busy || locationBusy}
          onClose={() => {
            requestKey.current++;
            setSelected(null);
          }}
        >
          <View style={s.row}>
            <Cover book={selected} small />
            <View style={{ flex: 1, gap: 6 }}>
              <Text style={s.heading}>{selected.title}</Text>
              <Text style={s.muted}>
                {selected.author} · {selected.publisher}
              </Text>
              <Text style={s.muted}>ISBN {selected.isbn13}</Text>
            </View>
          </View>
          <Text style={s.body}>
            이 책을 공유하는 이웃을 찾아보세요. 대여 기간은 책 주인이 설정한
            기간을 따릅니다.
          </Text>
          {
            <>
              <Text style={s.title}>검색 기준 위치</Text>
              <LocationSelector
                value={point}
                disabled={x.busy}
                onBusyChange={setLocationBusy}
                onMapOpenChange={setMapOpen}
                onChange={(next, address) => {
                  setPoint(next);
                  setSearchAddress(address ?? "");
                  setSearchPlaceId("");
                  setNearby(null);
                }}
              />
              <SavedPlacePicker
                social={x}
                disabled={x.busy || locationBusy || mapOpen}
                onSelect={(p) => {
                  setPoint({ lat: p.lat, lon: p.lon });
                  setSearchPlaceId(`saved`);
                  setNearby(null);
                }}
              />
              {!searchPlaceId && (
                <>
                  <Field
                    label="저장할 위치 이름 (선택)"
                    value={searchLabel}
                    onChangeText={setSearchLabel}
                    maxLength={120}
                  />
                  <Text style={s.muted}>
                    주변 검색을 실행하면 이 위치가 내 위치에 저장돼요.
                  </Text>
                </>
              )}
            </>
          }
          <Button
            disabled={x.busy || locationBusy || mapOpen}
            onPress={() => x.run(findNearby)}
          >
            주변 공유 책 찾기
          </Button>
          {!!detailError && (
            <Text accessibilityRole="alert" style={{ color: colors.red }}>
              {detailError}
            </Text>
          )}
          {nearby && (
            <>
              <Chips
                values={[
                  { key: "ALL", title: "전체" },
                  { key: "RENT", title: "빌리기" },
                  { key: "GIVEAWAY", title: "나눔" },
                  { key: "LIBRARY", title: "도서관" },
                ]}
                value={filter}
                onChange={setFilter}
              />
              {filter !== "LIBRARY" && (
                <>
                  <Field
                    label="이웃에게 보낼 메시지 (선택)"
                    value={comment}
                    onChangeText={setComment}
                    maxLength={1000}
                    multiline
                  />
                  <Text style={s.muted}>
                    나눔 완료 후 내 서재에 기록할 보관 장소입니다. 실제 만날
                    장소는 승인 후 별도로 합의해요.
                  </Text>
                  <StoragePlacePicker
                    social={x}
                    value={placeId}
                    onChange={setPlaceId}
                    onEditingChange={setStorageEditing}
                  />
                </>
              )}
              {nearby
                .filter(
                  (n) =>
                    filter === "ALL" ||
                    n.shareType === filter ||
                    (filter === "LIBRARY" && n.type === "LIBRARY"),
                )
                .map((n, i) => (
                  <Card key={`${n.userBookId ?? n.label}-${i}`}>
                    <View style={[s.row, { justifyContent: "space-between" }]}>
                      <Text style={s.title}>
                        {n.owner ?? n.label ?? "공유 장소"}
                      </Text>
                      <Badge warm={n.shareType === "GIVEAWAY"}>
                        {n.shareType === "GIVEAWAY"
                          ? "무료 나눔"
                          : n.shareType === "RENT"
                            ? `${n.loanPeriodDays}일 대여`
                            : "도서관"}
                      </Badge>
                    </View>
                    <Text style={s.muted}>
                      {n.distanceMinKm}~{n.distanceMaxKm}km 미만 ·{" "}
                      {n.type === "LIBRARY"
                        ? "공개 도서관 위치"
                        : n.handoffPlace?.visibility === "AREA"
                          ? "대략적인 지역 중심 기준"
                          : "정확한 장소 기준"}
                    </Text>
                    {n.type === "LIBRARY" && (
                      <>
                        <Text style={s.body}>
                          {n.address ?? "공개 주소 정보 없음"}
                        </Text>
                        <Text style={s.muted}>
                          소장 도서관 안내입니다. 실제 대출 가능 여부와 운영
                          시간은 도서관에서 확인해 주세요.
                        </Text>
                      </>
                    )}
                    {n.handoffPlace && (
                      <Text style={s.body}>
                        {n.handoffPlace.label} · {n.handoffPlace.availability}
                      </Text>
                    )}
                    <Button
                      secondary
                      disabled={
                        n.type === "LIBRARY"
                          ? typeof n.lat !== "number" ||
                            typeof n.lon !== "number"
                          : !n.handoffPlace
                      }
                      onPress={() =>
                        setPreview(
                          preview === `${n.userBookId ?? n.label}-${i}`
                            ? null
                            : `${n.userBookId ?? n.label}-${i}`,
                        )
                      }
                    >
                      {n.type === "LIBRARY"
                        ? "도서관 지도·길찾기"
                        : n.handoffPlace?.visibility === "AREA"
                          ? "대략적인 지역 보기"
                          : "정확한 장소·길찾기"}
                    </Button>
                    {preview === `${n.userBookId ?? n.label}-${i}` && (
                      <LocationPreview
                        place={
                          n.type === "LIBRARY"
                            ? {
                                visibility: "PUBLIC",
                                label: n.label ?? "도서관",
                                address: n.address,
                                lat: n.lat!,
                                lon: n.lon!,
                              }
                            : n.handoffPlace!
                        }
                        homepage={n.homepage}
                        phone={n.phone}
                        run={x.run}
                      />
                    )}
                    {n.type === "PRIVATE" && n.userBookId && (
                      <Button
                        disabled={x.busy || storageEditing}
                        onPress={() => request(n)}
                      >
                        {n.shareType === "GIVEAWAY"
                          ? "나눔 신청"
                          : "빌리기 신청"}
                      </Button>
                    )}
                  </Card>
                ))}
              {!nearby.length && (
                <Text style={s.muted}>주변에 공유 가능한 책이 없습니다.</Text>
              )}
            </>
          )}
          {!!x.error && (
            <Text accessibilityRole="alert" style={{ color: colors.red }}>
              {x.error}
            </Text>
          )}
        </Sheet>
      )}
    </>
  );
}
