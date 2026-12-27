import React, { useEffect, useState } from "react";
import { ActivityIndicator, Text, View } from "react-native";
import type { Social } from "./useSocialShare";
import type { Meeting, Transaction } from "./types";
import type { Point } from "./locationModel";
import { LocationSelector } from "./LocationSelector";
import { LocationPreview } from "./LocationPreview";
import { SavedPlacePicker } from "./SavedPlacePicker";
import { Badge, Button, Card, Field, colors, s } from "./ui";

export function MeetingPanel({
  social: x,
  kind,
  transaction: t,
}: {
  social: Social;
  kind: "loan" | "giveaway";
  transaction: Transaction;
}) {
  const owner = (t.ownerId ?? t.giverId) === x.actor;
  const offer = x.data.inventory.find(
    (b) => b.id === t.userBookId,
  )?.handoffPlace;
  const initial = offer?.visibility === "PUBLIC" ? offer : null;
  const [meeting, setMeeting] = useState<Meeting | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [label, setLabel] = useState(initial?.label ?? "");
  const [address, setAddress] = useState(initial?.address ?? "");
  const [point, setPoint] = useState<Point | null>(
    initial ? { lat: initial.lat, lon: initial.lon } : null,
  );
  const [consent, setConsent] = useState(false);
  const [locating, setLocating] = useState(false);
  const [mapOpen, setMapOpen] = useState(false);
  const endpoint = kind === "loan" ? "loans" : "giveaways";
  function summary(m: Meeting) {
    x.setData((d) => ({
      ...d,
      meetings: { ...d.meetings, [`${kind}:${t.id}`]: m },
      [kind === "loan" ? "loans" : "giveaways"]: d[
        kind === "loan" ? "loans" : "giveaways"
      ].map((item) =>
        item.id === t.id
          ? {
              ...item,
              meetingConfirmed: m.confirmed,
              meetingRevision: m.revision,
            }
          : item,
      ),
    }));
  }
  useEffect(() => {
    let live = true;
    setLoading(true);
    setError("");
    const load =
      x.mode === "live"
        ? x.api.meeting(endpoint, t.id)
        : Promise.resolve<Meeting>(
            x.data.meetings[`${kind}:${t.id}`] ?? {
              userBookId: t.userBookId,
              ownerId: t.ownerId ?? t.giverId ?? 2,
              revision: 0,
              confirmed: false,
              label: null,
              address: null,
              lat: null,
              lon: null,
            },
          );
    load
      .then((m) => {
        if (live) {
          setMeeting(m);
          summary(m);
        }
      })
      .catch((e) => {
        if (live)
          setError(
            e instanceof Error ? e.message : "장소를 불러오지 못했습니다.",
          );
      })
      .finally(() => {
        if (live) setLoading(false);
      });
    return () => {
      live = false;
    };
  }, [t.id, x.mode, t.meetingRevision, t.meetingConfirmed]);
  async function propose() {
    await x.run(async () => {
      if (!point || !label.trim() || !address.trim() || !consent)
        throw new Error(
          "정확한 장소와 주소를 입력하고 상대방 공개에 동의해 주세요.",
        );
      const result =
        x.mode === "live"
          ? await x.api.proposeMeeting(endpoint, t.id, {
              label: label.trim(),
              address: address.trim(),
              ...point,
            })
          : {
              userBookId: t.userBookId,
              ownerId: x.actor,
              label,
              address,
              ...point,
              revision: (meeting?.revision ?? 0) + 1,
              confirmed: false,
            };
      setMeeting(result);
      summary(result);
      setConsent(false);
      if (x.mode === "demo")
        await x.rememberPlace({
          visibility: "PUBLIC",
          label: label.trim(),
          address: address.trim(),
          ...point,
        });
      else {
        const savedPlaces = await x.api.savedPlaces();
        x.setData((d) => ({ ...d, savedPlaces }));
      }
    }, "정확한 장소를 제안했습니다. 상대방의 확인을 기다려 주세요.");
  }
  async function confirm() {
    await x.run(async () => {
      if (!meeting?.revision) return;
      let result: Meeting;
      try {
        result =
          x.mode === "live"
            ? await x.api.confirmMeeting(endpoint, t.id, meeting.revision)
            : { ...meeting, confirmed: true };
      } catch (e) {
        if (x.mode === "live") {
          const updated = await x.api.meeting(endpoint, t.id);
          setMeeting(updated);
          summary(updated);
        }
        throw e;
      }
      setMeeting(result);
      summary(result);
    }, "거래 장소를 확인했습니다. 이제 인수·전달을 진행할 수 있어요.");
  }
  return (
    <Card>
      <Text style={s.title}>이 거래에서 만날 정확한 장소</Text>
      <Text style={s.muted}>
        정확한 장소는 이 거래 상대방에게만 공개돼요. 소장자가 제안하고 신청자가
        확정하면 인수·전달할 수 있어요. 인수 전에는 양쪽 모두 취소할 수
        있습니다.
      </Text>
      {loading && <ActivityIndicator color={colors.green} />}
      {!!error && (
        <Text accessibilityRole="alert" style={{ color: colors.red }}>
          {error}
        </Text>
      )}
      {meeting && (
        <>
          <Badge>
            {meeting.confirmed
              ? "장소 확정"
              : meeting.revision
                ? "상대방 확인 대기"
                : "장소 제안 대기"}
          </Badge>
          {meeting.lat != null && meeting.lon != null && meeting.label && (
            <LocationPreview
              place={{
                visibility: "PUBLIC",
                label: meeting.label,
                address: meeting.address,
                lat: meeting.lat,
                lon: meeting.lon,
              }}
              run={x.run}
            />
          )}
          {!owner && meeting.revision > 0 && !meeting.confirmed && (
            <Button disabled={x.busy} onPress={confirm}>
              이 장소에 동의하고 확정
            </Button>
          )}
          {owner && (kind === "loan" || t.status === "APPROVED") && (
            <View style={{ gap: 14 }}>
              <Text style={s.muted}>
                변경 제안 시 기존 확정은 해제되고 상대방이 다시 확인해야 합니다.
              </Text>
              <Field
                label="제안할 정확한 장소 이름"
                value={label}
                onChangeText={setLabel}
                maxLength={120}
              />
              <SavedPlacePicker
                social={x}
                visibility="PUBLIC"
                disabled={x.busy || locating || mapOpen}
                onSelect={(p) => {
                  setPoint({ lat: p.lat, lon: p.lon });
                  setLabel(p.label);
                  setAddress(p.address ?? "");
                  setConsent(false);
                }}
              />
              <LocationSelector
                value={point}
                disabled={x.busy}
                onBusyChange={setLocating}
                onMapOpenChange={setMapOpen}
                onChange={(p, a) => {
                  setPoint(p);
                  setAddress(a ?? "");
                  setConsent(false);
                }}
              />
              <Field
                label="상대방에게만 공개할 정확한 주소"
                value={address}
                onChangeText={(v) => {
                  setAddress(v);
                  setConsent(false);
                }}
                maxLength={500}
                editable={!locating}
              />
              <Button
                secondary
                disabled={x.busy || locating}
                onPress={() => setConsent((v) => !v)}
              >
                {consent
                  ? "✓ 이 거래 상대방에게 주소 공개에 동의했어요"
                  : "이 거래 상대방에게 주소 공개에 동의"}
              </Button>
              <Button
                disabled={x.busy || locating || mapOpen || !consent}
                onPress={propose}
              >
                장소 제안 보내기
              </Button>
            </View>
          )}
        </>
      )}
    </Card>
  );
}
