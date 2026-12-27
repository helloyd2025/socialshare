import React, { useCallback, useEffect, useState } from "react";
import { Text, View } from "react-native";
import type { HandoffPlace } from "./types";
import type { Point } from "./locationModel";
import { LocationSelector } from "./LocationSelector";
import { Chips, Field, s } from "./ui";
import { SavedPlacePicker } from "./SavedPlacePicker";
import type { Social } from "./useSocialShare";

export function HandoffEditor({
  social,
  privateList = false,
  initial,
  source,
  onChange,
  onBusyChange,
  onMapOpenChange,
  disabled,
}: {
  social: Social;
  privateList?: boolean;
  initial?: HandoffPlace | null;
  source?: HandoffPlace | null;
  onChange: (p: HandoffPlace | null) => void;
  onBusyChange?: (b: boolean) => void;
  onMapOpenChange?: (b: boolean) => void;
  disabled?: boolean;
}) {
  // A coarse public snapshot is never an exact editable source.
  const exact =
    source ??
    (initial?.address && !initial.area
      ? initial
      : initial?.visibility === "PUBLIC"
        ? initial
        : null);
  const [visibility, setVisibility] = useState(
    privateList ? "PUBLIC" : (initial?.visibility ?? "PUBLIC"),
  );
  const [label, setLabel] = useState(exact?.label ?? "");
  const [areaLabel, setAreaLabel] = useState(
    initial?.visibility === "AREA" ? initial.label : "",
  );
  const [address, setAddress] = useState(exact?.address ?? "");
  const [point, setPoint] = useState<Point | null>(
    exact ? { lat: exact.lat, lon: exact.lon } : null,
  );
  const [working, setWorking] = useState(false);
  const [editingMap, setEditingMap] = useState(false);
  const [availability, setAvailability] = useState(initial?.availability ?? "");
  const mapChanged = useCallback(
    (open: boolean) => {
      setEditingMap(open);
      onMapOpenChange?.(open);
    },
    [onMapOpenChange],
  );
  useEffect(() => {
    const publicLabel = visibility === "AREA" ? areaLabel : label;
    onChange(
      point && publicLabel.trim() && address.trim()
        ? {
            visibility: visibility as "PUBLIC" | "AREA",
            label: publicLabel.trim(),
            address: address.trim(),
            ...point,
            availability,
            area: null,
          }
        : null,
    );
  }, [visibility, label, areaLabel, address, point, availability, onChange]);
  return (
    <View style={{ gap: 16 }}>
      <Text style={s.title}>
        {privateList ? "저장할 위치" : "거래 장소와 공개 범위"}
      </Text>
      <Text style={s.muted}>
        {privateList
          ? "정확한 주소와 위치를 본인 목록에 저장해요. 공개 범위는 책에서 정해요."
          : "보관 주소와 별도로, 거래 위치를 어디까지 공개할지 선택하세요."}
      </Text>
      {!privateList && (
        <Chips
          disabled={disabled || working || editingMap}
          value={visibility}
          onChange={(v) => setVisibility(v as "PUBLIC" | "AREA")}
          values={[
            {
              key: "PUBLIC",
              title: "정확한 장소 공개",
            },
            {
              key: "AREA",
              title: "대략적인 지역 공개",
            },
          ]}
        />
      )}
      {!privateList && (
        <Text style={s.muted}>
          {visibility === "PUBLIC"
            ? "주소와 지도 핀을 누구나 볼 수 있어요. 역·카페 등 만날 장소를 선택해 주세요."
            : "다른 사람에게는 지역만 보여요. 선택한 정확한 주소·좌표는 내 위치에 저장하고, 만날 장소는 승인 후 정해요."}
        </Text>
      )}
      {!exact && initial?.visibility === "AREA" && (
        <Text style={s.muted}>
          기존 지역 정보에는 정확한 좌표가 없어요. 위치를 다시 선택해 주세요.
        </Text>
      )}
      <SavedPlacePicker
        social={social}
        visibility="PUBLIC"
        disabled={disabled || working || editingMap}
        onSelect={(p) => {
          setLabel(p.label);
          setAddress(p.address ?? "");
          setPoint({ lat: p.lat, lon: p.lon });
          if (privateList) setAvailability(p.availability ?? "");
        }}
      />
      <Field
        label={
          privateList
            ? "위치 이름"
            : visibility === "PUBLIC"
              ? "만날 장소 이름"
              : "지역 이름 (상세 주소 제외)"
        }
        value={visibility === "AREA" ? areaLabel : label}
        onChangeText={visibility === "AREA" ? setAreaLabel : setLabel}
        maxLength={120}
        placeholder={
          visibility === "PUBLIC" ? "예: 성수역 2번 출구" : "예: 성수동 일대"
        }
        editable={!disabled && !working}
      />
      <LocationSelector
        value={point}
        includeAddress
        disabled={disabled}
        onBusyChange={(busy) => {
          setWorking(busy);
          onBusyChange?.(busy);
        }}
        onMapOpenChange={mapChanged}
        onChange={(p, a) => {
          setPoint(p);
          setAddress(a ?? "");
        }}
      />
      <Field
        label={
          privateList
            ? "주소"
            : visibility === "AREA"
              ? "선택한 정확한 주소 (본인만 확인)"
              : "공개할 정확한 주소"
        }
        value={address}
        onChangeText={setAddress}
        maxLength={500}
        editable={!disabled && !working}
      />
      <Field
        label={privateList ? "위치 안내" : "거래 가능 시간·안내 (공개)"}
        value={availability}
        onChangeText={setAvailability}
        maxLength={300}
        placeholder="예: 평일 19~21시, 역 출구 앞"
        editable={!disabled && !working}
      />
    </View>
  );
}
