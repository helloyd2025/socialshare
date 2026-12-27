import React, { useEffect, useState } from "react";
import { Text, View } from "react-native";
import type { Social } from "./useSocialShare";
import type { Book, ShareType, UserBook, HandoffPlace } from "./types";
import { demoBooks } from "./demo";
import { StoragePlacePicker } from "./StoragePlacePicker";
import { normalizeHandoff } from "./handoff";
import { HandoffEditor } from "./HandoffEditor";
import { integer, label } from "./policy";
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
  s,
  Sheet,
} from "./ui";

export function Library({
  social: x,
  onRegister,
  initialEdit,
  editorOnly = false,
  onEditorClose,
}: {
  social: Social;
  onRegister: () => void;
  initialEdit?: UserBook;
  editorOnly?: boolean;
  onEditorClose?: () => void;
}) {
  const [filter, setFilter] = useState("ALL");
  const [edit, setEdit] = useState<UserBook | null>(null);
  const [share, setShare] = useState<ShareType>("RENT");
  const [days, setDays] = useState("14");
  const [comment, setComment] = useState("");
  const [handoff, setHandoff] = useState<HandoffPlace | null>(null);
  const [locationBusy, setLocationBusy] = useState(false);
  const [mapOpen, setMapOpen] = useState(false);
  const [storageEditing, setStorageEditing] = useState(false);
  const [status, setStatus] = useState("AVAILABLE");
  const [place, setPlace] = useState("");
  const [deleting, setDeleting] = useState(false);
  const books = x.data.inventory.filter(
    (b) => filter === "ALL" || b.shareType === filter,
  );
  function open(b: UserBook) {
    setEdit(b);
    setHandoff(b.handoffPlace ?? null);
    setShare(b.shareType);
    setDays(String(b.loanPeriodDays ?? 14));
    setComment(b.comment ?? "");
    setStatus(b.status);
    setPlace(b.locationId ? String(b.locationId) : "");
    setDeleting(false);
  }
  useEffect(() => {
    if (initialEdit) open(initialEdit);
  }, [initialEdit?.id]);
  function closeEditor() {
    setEdit(null);
    onEditorClose?.();
  }
  async function save() {
    await x.run(async () => {
      if (!edit) return;
      if (!handoff) throw new Error("거래 장소와 공개 범위를 설정해 주세요.");
      const loanPeriodDays = share === "RENT" ? integer(days, 1, 30) : null;
      const savedSource =
        x.mode === "demo"
          ? await x.rememberPlace({
              ...handoff,
              visibility: "PUBLIC",
              area: null,
            })
          : null;
      if (x.mode === "demo")
        x.setData((d) => ({
          ...d,
          inventory: d.inventory.map((b) =>
            b.id === edit.id
              ? {
                  ...b,
                  shareType: share,
                  loanPeriodDays,
                  comment,
                  status,
                  ...(place ? { locationId: Number(place) } : {}),
                  handoffPlace: normalizeHandoff(handoff!),
                  handoffSourcePlaceId: savedSource!.id,
                  handoffSourcePlace: savedSource!.place,
                }
              : b,
          ),
        }));
      else {
        await x.api.updateBook({
          id: edit.id,
          handoffPlace: handoff,
          shareType: share,
          loanPeriodDays,
          comment,
          status,
          ...(place ? { locationId: Number(place) } : {}),
        });
        await x.load();
      }
      closeEditor();
    }, "책 정보와 위치를 저장했습니다.");
  }
  async function remove() {
    await x.run(async () => {
      if (!edit) return;
      if (x.mode === "demo")
        x.setData((d) => ({
          ...d,
          inventory: d.inventory.filter((b) => b.id !== edit.id),
        }));
      else {
        await x.api.deleteBook(edit.id);
        await x.load();
      }
      closeEditor();
    }, "서재에서 책을 삭제했습니다.");
  }
  return (
    <>
      {!editorOnly && (
        <>
          <Heading
            title="나의 작은 서재"
            sub="책장 속 이야기를 이웃과 나눠보세요."
            right={
              <Button icon="add" onPress={onRegister}>
                책 등록
              </Button>
            }
          />
          <View style={[s.row, { marginBottom: 24 }]}>
            {[
              { title: "보유 도서", count: x.data.inventory.length },
              {
                title: "대여로 공유",
                count: x.data.inventory.filter((b) => b.shareType === "RENT")
                  .length,
              },
              {
                title: "무료 나눔",
                count: x.data.inventory.filter(
                  (b) => b.shareType === "GIVEAWAY",
                ).length,
              },
            ].map((stat) => (
              <Card key={stat.title} style={{ flex: 1, padding: 16 }}>
                <Text
                  style={{
                    fontSize: 28,
                    fontWeight: "600",
                    color: colors.green,
                  }}
                >
                  {stat.count}
                  <Text style={s.muted}> 권</Text>
                </Text>
                <Text style={s.muted}>{stat.title}</Text>
              </Card>
            ))}
          </View>
          <Chips
            values={[
              { key: "ALL", title: "전체" },
              { key: "RENT", title: "대여" },
              { key: "GIVEAWAY", title: "나눔" },
            ]}
            value={filter}
            onChange={setFilter}
          />
          <View style={{ marginTop: 20, gap: 14 }}>
            {books.map((b) => (
              <Card key={b.id}>
                <View style={s.row}>
                  <Cover book={b} small />
                  <View style={{ flex: 1, gap: 6 }}>
                    <Badge warm={b.shareType === "GIVEAWAY"}>
                      {b.shareType === "RENT"
                        ? `${b.loanPeriodDays}일 대여`
                        : "무료 나눔"}
                    </Badge>
                    <Text style={s.title}>{b.title}</Text>
                    <Text style={s.muted}>
                      {b.author} · {label(b.status)}
                    </Text>
                  </View>
                </View>
                {b.comment && <Text style={s.muted}>{b.comment}</Text>}
                {!b.handoffPlace && (
                  <Text style={s.muted}>
                    거래 장소·공개 범위를 설정하면 주변 검색에 표시됩니다.
                  </Text>
                )}
                <Button
                  secondary
                  disabled={!["AVAILABLE", "HIDDEN"].includes(b.status)}
                  onPress={() => open(b)}
                >
                  책 정보 관리
                </Button>
              </Card>
            ))}
          </View>
          {!books.length && (
            <Empty
              title="책장이 기다리고 있어요"
              detail="읽은 책을 등록하고 이웃과 나눠보세요."
              action={<Button onPress={onRegister}>첫 책 등록하기</Button>}
            />
          )}
        </>
      )}
      {edit && (
        <Sheet
          title="책 정보 관리"
          busy={x.busy || locationBusy}
          onClose={closeEditor}
        >
          <Text style={s.title}>{edit.title}</Text>
          <Chips
            values={[
              { key: "RENT", title: "대여" },
              { key: "GIVEAWAY", title: "무료 나눔" },
            ]}
            value={share}
            onChange={(v) => setShare(v as ShareType)}
          />
          {share === "RENT" && (
            <Field
              label="대여 기간 (1~30일)"
              value={days}
              onChangeText={setDays}
              keyboardType="number-pad"
            />
          )}
          <Field
            label="책 소개"
            value={comment}
            onChangeText={setComment}
            multiline
            maxLength={1000}
          />
          <Chips
            values={[
              { key: "AVAILABLE", title: "공유 가능" },
              { key: "HIDDEN", title: "공유 숨기기" },
            ]}
            value={status}
            onChange={setStatus}
          />
          <Text style={s.muted}>
            보관 장소 (선택하지 않으면 현재 장소 유지)
          </Text>
          <StoragePlacePicker
            social={x}
            value={place}
            onChange={setPlace}
            onEditingChange={setStorageEditing}
          />
          <HandoffEditor
            social={x}
            key={edit.id}
            initial={edit.handoffPlace}
            source={edit.handoffSourcePlace}
            onChange={setHandoff}
            disabled={x.busy}
            onBusyChange={setLocationBusy}
            onMapOpenChange={setMapOpen}
          />
          <Button
            disabled={x.busy || locationBusy || mapOpen || storageEditing}
            onPress={save}
          >
            변경 저장
          </Button>
          {deleting ? (
            <Card>
              <Text style={s.body}>이 책을 내 서재에서 삭제할까요?</Text>
              <Button danger disabled={x.busy} onPress={remove}>
                삭제 확인
              </Button>
              <Button secondary onPress={() => setDeleting(false)}>
                돌아가기
              </Button>
            </Card>
          ) : (
            <Button secondary onPress={() => setDeleting(true)}>
              서재에서 삭제
            </Button>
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

export function RegisterBook({
  social: x,
  onClose,
}: {
  social: Social;
  onClose: () => void;
}) {
  const [method, setMethod] = useState("isbn");
  const [title, setTitle] = useState("");
  const [author, setAuthor] = useState("");
  const [publisher, setPublisher] = useState("");
  const [category, setCategory] = useState("LITERATURE");
  const [isbn, setIsbn] = useState("");
  const [place, setPlace] = useState(
    String(x.data.places.find((p) => p.is_active)?.id ?? ""),
  );
  const [share, setShare] = useState<ShareType>("RENT");
  const [days, setDays] = useState("14");
  const [comment, setComment] = useState("");
  const [handoff, setHandoff] = useState<HandoffPlace | null>(null);
  const [locationBusy, setLocationBusy] = useState(false);
  const [mapOpen, setMapOpen] = useState(false);
  const [storageEditing, setStorageEditing] = useState(false);
  const [suggestion, setSuggestion] = useState<Book | null>(null);
  async function request() {
    await x.run(async () => {
      if (method === "isbn" && !/^\d{13}$/.test(isbn))
        throw new Error("숫자 13자리 ISBN을 입력해 주세요.");
      if (
        method === "manual" &&
        (!title.trim() || !author.trim() || !publisher.trim())
      )
        throw new Error("제목, 저자, 출판사를 모두 입력해 주세요.");
      const location = x.data.places.find(
        (p) => p.id === Number(place) && p.is_active,
      );
      if (!handoff) throw new Error("거래 장소와 공개 범위를 설정해 주세요.");
      if (!location)
        throw new Error("보관할 위치를 내 위치에서 선택하거나 추가해 주세요.");
      const loanPeriodDays = share === "RENT" ? integer(days, 1, 30) : null;
      if (x.mode === "demo")
        setSuggestion(
          method === "isbn"
            ? (demoBooks.find((b) => b.isbn13 === isbn) ?? {
                ...demoBooks[0],
                isbn13: isbn,
              })
            : { title, author, publisher, isbn13: `demo-${Date.now()}` },
        );
      else
        setSuggestion(
          await x.api.register({
            ...(method === "isbn"
              ? { isbn13: isbn }
              : {
                  title: title.trim(),
                  author: author.trim(),
                  publisher: publisher.trim(),
                  class_nm: category,
                  volume: 1,
                }),
            locationId: location.id,
            handoffPlace: handoff,
            shareType: share,
            loanPeriodDays,
            comment,
            status: "AVAILABLE",
          }),
        );
    });
  }
  async function confirm(confirmed: boolean) {
    await x.run(
      async () => {
        const savedSource =
          x.mode === "demo" && confirmed && handoff
            ? await x.rememberPlace({
                ...handoff,
                visibility: "PUBLIC",
                area: null,
              })
            : null;
        if (x.mode === "demo" && confirmed && suggestion)
          x.setData((d) => ({
            ...d,
            inventory: [
              {
                ...suggestion,
                handoffPlace: normalizeHandoff(handoff!),
                handoffSourcePlaceId: savedSource!.id,
                handoffSourcePlace: savedSource!.place,
                id: Date.now(),
                shareType: share,
                loanPeriodDays: share === "RENT" ? Number(days) : null,
                comment,
                status: "AVAILABLE",
                locationId: Number(place),
              },
              ...d.inventory,
            ],
          }));
        if (x.mode === "live") {
          await x.api.confirmRegistration(confirmed);
          await x.load();
        }
        if (confirmed) onClose();
        else setSuggestion(null);
      },
      confirmed ? "내 서재에 책을 등록했습니다." : undefined,
    );
  }
  return (
    <Sheet
      title={suggestion ? "이 책이 맞나요?" : "새 책 등록"}
      busy={x.busy || locationBusy}
      onClose={onClose}
    >
      {suggestion ? (
        <>
          <View style={s.row}>
            <Cover book={suggestion} small />
            <View style={{ flex: 1 }}>
              <Text style={s.title}>{suggestion.title}</Text>
              <Text style={s.muted}>
                {suggestion.author} · {suggestion.publisher}
              </Text>
            </View>
          </View>
          <Text style={s.body}>
            서버가 찾은 책을 확인하고 10분 안에 등록을 완료해 주세요.
          </Text>
          <Button disabled={x.busy} onPress={() => confirm(true)}>
            맞아요, 등록할게요
          </Button>
          <Button secondary disabled={x.busy} onPress={() => confirm(false)}>
            다른 책이에요
          </Button>
        </>
      ) : (
        <>
          <Chips
            values={[
              { key: "isbn", title: "ISBN으로 등록" },
              { key: "manual", title: "직접 입력" },
            ]}
            value={method}
            onChange={setMethod}
          />
          {method === "isbn" ? (
            <>
              <Text style={s.muted}>
                책 뒷면의 ISBN 13자리를 입력해 주세요.
              </Text>
              <Field
                label="ISBN"
                value={isbn}
                onChangeText={setIsbn}
                keyboardType="number-pad"
                maxLength={13}
                placeholder="9788936434267"
              />
            </>
          ) : (
            <>
              <Field label="도서 제목" value={title} onChangeText={setTitle} />
              <Field label="저자" value={author} onChangeText={setAuthor} />
              <Field
                label="출판사"
                value={publisher}
                onChangeText={setPublisher}
              />
              <Text style={s.title}>도서 분류</Text>
              <Chips
                values={[
                  "GENERALIA:총류",
                  "PHILOSOPHY:철학",
                  "RELIGION:종교",
                  "SOCIAL:사회과학",
                  "NATURAL:자연과학",
                  "TECHNOLOGY:기술과학",
                  "ARTS:예술",
                  "LANGUAGE:언어",
                  "LITERATURE:문학",
                  "HISTORY:역사",
                ].map((v) => ({
                  key: v.split(":")[0],
                  title: v.split(":")[1],
                }))}
                value={category}
                onChange={setCategory}
              />
            </>
          )}
          <Text style={s.title}>어떻게 나눌까요?</Text>
          <Chips
            values={[
              { key: "RENT", title: "빌려주기" },
              { key: "GIVEAWAY", title: "무료 나눔" },
            ]}
            value={share}
            onChange={(v) => setShare(v as ShareType)}
          />
          {share === "RENT" && (
            <Field
              label="대여 기간 (1~30일)"
              value={days}
              onChangeText={setDays}
              keyboardType="number-pad"
            />
          )}
          <Text style={s.title}>보관 장소</Text>
          <StoragePlacePicker
            social={x}
            value={place}
            onChange={setPlace}
            onEditingChange={setStorageEditing}
          />
          {!x.data.places.some((p) => p.is_active) && (
            <Text style={s.muted}>아래에서 보관 장소를 추가해 주세요.</Text>
          )}
          <Field
            label="이웃에게 전할 책 소개 (선택)"
            value={comment}
            onChangeText={setComment}
            maxLength={1000}
            multiline
          />
          <HandoffEditor
            social={x}
            initial={handoff}
            onChange={setHandoff}
            disabled={x.busy}
            onBusyChange={setLocationBusy}
            onMapOpenChange={setMapOpen}
          />
          <Button
            disabled={
              x.busy ||
              locationBusy ||
              mapOpen ||
              storageEditing ||
              !x.data.places.some((p) => p.is_active)
            }
            onPress={request}
          >
            책 정보 확인하기
          </Button>
        </>
      )}
      {!!x.error && (
        <Text accessibilityRole="alert" style={{ color: colors.red }}>
          {x.error}
        </Text>
      )}
    </Sheet>
  );
}
