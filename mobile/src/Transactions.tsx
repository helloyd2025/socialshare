import React, { useEffect, useState } from "react";
import { Text, View } from "react-native";
import type { Social } from "./useSocialShare";
import type { Extension, Transaction, TransactionKind } from "./types";
import { actions, canSeeLocation, expired, integer, label } from "./policy";
import {
  Badge,
  Button,
  Card,
  Chips,
  colors,
  Empty,
  Field,
  Heading,
  Icon,
  s,
  Sheet,
} from "./ui";
import { demoBooks } from "./demo";
import { MeetingPanel } from "./MeetingPanel";

const date = (v?: string) => (v ? new Date(v).toLocaleString("ko-KR") : "—");
export function Transactions({ social: x }: { social: Social }) {
  const [kind, setKind] = useState<TransactionKind>("application");
  const [selected, setSelected] = useState<Transaction | null>(null);
  const [extensions, setExtensions] = useState<Extension[]>([]);
  const [extensionPage, setExtensionPage] = useState(0);
  const [extensionTotal, setExtensionTotal] = useState(0);
  const [days, setDays] = useState("7");
  const [comment, setComment] = useState("");
  const [extending, setExtending] = useState(false);
  const [confirmAction, setConfirmAction] = useState<string | null>(null);
  const [tick, setTick] = useState(Date.now());
  useEffect(() => {
    const id = setInterval(() => setTick(Date.now()), 30000);
    return () => clearInterval(id);
  }, []);
  const list =
    kind === "application"
      ? x.data.applications
      : kind === "loan"
        ? x.data.loans
        : x.data.giveaways;
  const current = selected
    ? (list.find((t) => t.id === selected.id) ?? selected)
    : null;
  const title = (t: Transaction) =>
    t.title ??
    x.bookTitles[t.userBookId] ??
    x.data.inventory.find((b) => b.id === t.userBookId)?.title ??
    (x.mode === "demo"
      ? demoBooks[Math.abs(t.userBookId - 101) % demoBooks.length].title
      : `공유 도서 #${t.userBookId}`);
  async function loadExtensions(t: Transaction, page = 0) {
    if (kind !== "loan") return;
    if (x.mode === "demo") {
      setExtensions(x.data.extensions.filter((e) => e.loanHistoryId === t.id));
      setExtensionTotal(1);
    } else {
      const response = await x.api.extensions(t.id, page);
      setExtensions(response.items);
      setExtensionTotal(response.totalPages);
    }
    setExtensionPage(page);
  }
  function open(t: Transaction) {
    setSelected(t);
    setExtensions([]);
    setExtensionPage(0);
    setExtensionTotal(0);
    setExtending(false);
    setConfirmAction(null);
    void x.run(() => loadExtensions(t));
  }
  async function act(key: string) {
    if (key === "EXTEND") {
      setExtending(true);
      return;
    }
    await x.run(async () => {
      if (!current) return;
      if (x.mode === "live") {
        if (key === "CANCEL_APPROVED_LOAN")
          await x.api.cancelApprovedLoan(current.id);
        else if (kind === "giveaway")
          await x.api.giveawayAction(current.id, key);
        else
          await x.api.loanAction(
            current.userBookId,
            key,
            current.applicantId ?? current.borrowerId,
            comment,
          );
        await x.load();
      } else {
        const targetStatus: Record<string, string> = {
          APPROVE_LOAN: "APPROVED",
          REJECT_LOAN: "REJECTED",
          CANCEL_LOAN: "CANCELED",
          CONFIRM_LOAN: "LOANED",
          VOID_LOAN: "CANCELED",
          CANCEL_APPROVED_LOAN: "CANCELED",
          CONFIRM_RETURN: "RETURNED",
          APPROVE: "APPROVED",
          REJECT: "REJECTED",
          CANCEL: "CANCELED",
          DELIVERY: "DELIVERED",
          COMPLETION: "COMPLETED",
        };
        const status = targetStatus[key] ?? current.status;
        x.setData((d) => {
          const prop =
            kind === "application"
              ? "applications"
              : kind === "loan"
                ? "loans"
                : "giveaways";
          const updated = {
            ...current,
            status,
            ...(key === "CONFIRM_LOAN"
              ? { dueDate: new Date(Date.now() + 14 * 86400000).toISOString() }
              : {}),
          };
          const next = {
            ...d,
            [prop]: d[prop].map((t) => (t.id === current.id ? updated : t)),
          };
          if (key === "APPROVE_LOAN")
            next.loans = [
              {
                ...updated,
                id: Date.now(),
                borrowerId: current.applicantId,
                pickupExpiresAt: new Date(
                  Date.now() + 72 * 3600000,
                ).toISOString(),
              },
              ...next.loans,
            ];
          const bookStatus =
            key === "APPROVE_LOAN"
              ? "PENDING_LOAN"
              : key === "CONFIRM_LOAN" || key === "CANCEL_RETURN"
                ? "LOANED"
                : key === "REQUEST_RETURN"
                  ? "PENDING_RETURN"
                  : key === "CONFIRM_RETURN" ||
                      key === "VOID_LOAN" ||
                      key === "CANCEL_APPROVED_LOAN"
                    ? "AVAILABLE"
                    : kind === "giveaway" &&
                        ["APPROVE", "DELIVERY"].includes(key)
                      ? "PENDING_GIVEAWAY"
                      : undefined;
          if (bookStatus)
            next.inventory = next.inventory.map((b) =>
              b.id === current.userBookId ? { ...b, status: bookStatus } : b,
            );
          if (key === "COMPLETION")
            next.inventory = next.inventory.filter(
              (b) => b.id !== current.userBookId,
            );
          return next;
        });
      }
      setSelected(null);
      setConfirmAction(null);
    }, "거래를 처리했습니다.");
  }
  async function extend() {
    await x.run(async () => {
      if (!current) return;
      const requestedDays = integer(days, 1, 14);
      if (extensions.some((e) => e.status === "REQUESTED"))
        throw new Error("이미 처리 대기 중인 연장 신청이 있습니다.");
      if (x.mode === "live") {
        await x.api.extend(current.id, requestedDays, comment);
        await loadExtensions(current);
      } else {
        const ext = {
          id: Date.now(),
          loanHistoryId: current.id,
          status: "REQUESTED",
          requestedDays,
          comment,
        };
        x.setData((d) => ({ ...d, extensions: [ext, ...d.extensions] }));
        setExtensions([ext, ...extensions]);
      }
      setExtending(false);
    }, "연장 신청을 보냈습니다.");
  }
  async function extensionAction(ext: Extension, action: string) {
    await x.run(async () => {
      if (!current) return;
      if (x.mode === "live") {
        await x.api.extensionAction(current.id, ext.id, action);
        await x.load();
        await loadExtensions(current);
      } else {
        const status =
          action === "APPROVE"
            ? "APPROVED"
            : action === "REJECT"
              ? "REJECTED"
              : "CANCELED";
        x.setData((d) => ({
          ...d,
          extensions: d.extensions.map((e) =>
            e.id === ext.id ? { ...e, status } : e,
          ),
          loans: d.loans.map((t) =>
            t.id === current.id && action === "APPROVE"
              ? {
                  ...t,
                  extensionCount: 1,
                  dueDate: new Date(
                    new Date(t.dueDate!).getTime() +
                      ext.requestedDays * 86400000,
                  ).toISOString(),
                }
              : t,
          ),
        }));
        setExtensions((es) =>
          es.map((e) => (e.id === ext.id ? { ...e, status } : e)),
        );
      }
    }, "연장 신청을 처리했습니다.");
  }
  return (
    <>
      <Heading
        title="책으로 이어진 약속"
        sub="신청부터 반납까지, 여기서 함께 확인해요."
        right={<Icon name="swap-horizontal-outline" color={colors.green} />}
      />
      <Chips
        values={[
          { key: "application", title: "대여 신청" },
          { key: "loan", title: "대여·반납" },
          { key: "giveaway", title: "무료 나눔" },
        ]}
        value={kind}
        onChange={(v) => setKind(v as TransactionKind)}
      />
      <View style={{ gap: 14, marginTop: 24 }}>
        {list.map((t) => {
          const isOwner = (t.ownerId ?? t.giverId) === x.actor;
          const isExpired =
            (kind === "application" &&
              expired(t.expiresAt, tick) &&
              t.status === "REQUESTED") ||
            (kind === "loan" &&
              t.status === "APPROVED" &&
              expired(t.pickupExpiresAt, tick));
          return (
            <Card key={t.id}>
              <View style={[s.row, { justifyContent: "space-between" }]}>
                <Badge warm={t.overdue}>
                  {t.overdue
                    ? "반납 기한 지남"
                    : isExpired
                      ? "기한 만료"
                      : label(t.status)}
                </Badge>
                <Text style={s.muted}>
                  {isOwner ? "내가 나누는 책" : "내가 받는 책"}
                </Text>
              </View>
              <Text style={s.title}>{title(t)}</Text>
              <Text style={s.muted}>
                거래 #{t.id} · {kind === "giveaway" ? "나눔" : "대여"}
                {t.dueDate ? ` · 반납 ${date(t.dueDate)}` : ""}
              </Text>
              {t.pickupExpiresAt && (
                <Text style={s.muted}>인수 기한 {date(t.pickupExpiresAt)}</Text>
              )}
              {t.expiresAt && (
                <Text style={s.muted}>신청 기한 {date(t.expiresAt)}</Text>
              )}
              <Button secondary disabled={x.busy} onPress={() => open(t)}>
                상세 및 진행
              </Button>
            </Card>
          );
        })}
      </View>
      {!list.length && (
        <Empty
          title="아직 거래가 없어요"
          detail="책 찾기에서 이웃의 책을 빌리거나 나눔을 신청해 보세요."
        />
      )}
      {x.mode === "live" && (
        <View style={[s.row, { justifyContent: "center", marginTop: 20 }]}>
          <Button
            secondary
            disabled={x.busy || x.pages[kind] === 0}
            onPress={() => x.run(() => x.paginate(kind, -1))}
          >
            이전
          </Button>
          <Text style={s.muted}>
            {x.pages[kind] + 1} / {Math.max(x.totals[kind], 1)}
          </Text>
          <Button
            secondary
            disabled={x.busy || x.pages[kind] + 1 >= x.totals[kind]}
            onPress={() => x.run(() => x.paginate(kind, 1))}
          >
            다음
          </Button>
        </View>
      )}
      {current && (
        <Sheet
          title="거래 상세"
          busy={x.busy}
          onClose={() => setSelected(null)}
        >
          <Badge>{label(current.status)}</Badge>
          <Text style={s.heading}>{title(current)}</Text>
          <Text style={s.muted}>
            거래 #{current.id} · 도서 #{current.userBookId}
          </Text>
          {current.dueDate && (
            <Text style={s.body}>반납 기한: {date(current.dueDate)}</Text>
          )}
          {current.pickupExpiresAt && (
            <Text style={s.body}>
              인수 기한: {date(current.pickupExpiresAt)}
              {"\n"}승인 후 72시간 이내에 책을 인수해 주세요.
            </Text>
          )}
          {kind !== "application" && canSeeLocation(kind, current, tick) && (
            <MeetingPanel
              key={`${kind}-${current.id}`}
              social={x}
              kind={kind}
              transaction={current}
            />
          )}
          {kind === "loan" && current.status === "LOANED" && (
            <Text style={s.muted}>
              반납 신청 → 책 전달 → 소유자 반납 확인 순으로 진행해 주세요. 현재
              계약 상태에 따라 진행 가능한 작업만 표시됩니다.
            </Text>
          )}
          <Field
            label="메시지 (선택)"
            value={comment}
            onChangeText={setComment}
            multiline
            maxLength={1000}
          />
          {actions(kind, current, x.actor, tick).map((a) => (
            <Button
              key={a.key}
              disabled={x.busy}
              secondary={a.danger}
              onPress={() =>
                a.danger ||
                [
                  "CONFIRM_LOAN",
                  "CONFIRM_RETURN",
                  "DELIVERY",
                  "COMPLETION",
                ].includes(a.key)
                  ? setConfirmAction(a.key)
                  : act(a.key)
              }
            >
              {a.label}
            </Button>
          ))}
          {confirmAction && (
            <Card>
              <Text style={s.body}>
                “
                {
                  actions(kind, current, x.actor, tick).find(
                    (a) => a.key === confirmAction,
                  )?.label
                }
                ” 처리를 진행할까요? 인수 전 취소에는 별도 불이익을 부과하지
                않습니다. 인수·전달 확인은 실제 전달 후 진행해 주세요.
              </Text>
              <Button disabled={x.busy} onPress={() => act(confirmAction)}>
                확인하고 진행
              </Button>
              <Button secondary onPress={() => setConfirmAction(null)}>
                돌아가기
              </Button>
            </Card>
          )}
          {kind === "loan" && (
            <>
              <Text style={s.title}>기간 연장 내역</Text>
              <Text style={s.muted}>
                반납 기한 전 1회, 최대 14일까지 신청할 수 있어요.
              </Text>
              {extensions.map((e) => (
                <Card key={e.id}>
                  <Text style={s.body}>
                    {e.requestedDays}일 연장 · {label(e.status)}
                  </Text>
                  {e.status === "REQUESTED" &&
                    (current.ownerId === x.actor ? (
                      <View style={s.row}>
                        <Button
                          disabled={x.busy}
                          onPress={() => extensionAction(e, "APPROVE")}
                        >
                          승인
                        </Button>
                        <Button
                          secondary
                          disabled={x.busy}
                          onPress={() => extensionAction(e, "REJECT")}
                        >
                          거절
                        </Button>
                      </View>
                    ) : (
                      <Button
                        secondary
                        disabled={x.busy}
                        onPress={() => extensionAction(e, "CANCEL")}
                      >
                        연장 신청 취소
                      </Button>
                    ))}
                </Card>
              ))}
              {!extensions.length && (
                <Text style={s.muted}>연장 내역이 없습니다.</Text>
              )}
              {extensionTotal > 1 && (
                <View style={s.row}>
                  <Button
                    secondary
                    disabled={x.busy || extensionPage === 0}
                    onPress={() =>
                      x.run(() => loadExtensions(current, extensionPage - 1))
                    }
                  >
                    이전
                  </Button>
                  <Text style={s.muted}>
                    {extensionPage + 1} / {extensionTotal}
                  </Text>
                  <Button
                    secondary
                    disabled={x.busy || extensionPage + 1 >= extensionTotal}
                    onPress={() =>
                      x.run(() => loadExtensions(current, extensionPage + 1))
                    }
                  >
                    다음
                  </Button>
                </View>
              )}
            </>
          )}
          {extending && (
            <Card>
              <Field
                label="연장할 기간 (1~14일)"
                value={days}
                onChangeText={setDays}
                keyboardType="number-pad"
              />
              <Button disabled={x.busy} onPress={extend}>
                연장 신청 보내기
              </Button>
            </Card>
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
