import React, { useEffect, useState } from "react";
import { Text, View } from "react-native";
import type { Social } from "./useSocialShare";
import type { Point } from "./locationModel";
import { LocationSelector } from "./LocationSelector";
import { SavedPlacePicker } from "./SavedPlacePicker";
import { Button, Card, Chips, Field, s } from "./ui";

export function StoragePlacePicker({
  social: x,
  value,
  onChange,
  onEditingChange,
}: {
  social: Social;
  value: string;
  onChange: (id: string) => void;
  onEditingChange?: (b: boolean) => void;
}) {
  const [open, setOpen] = useState(false),
    [name, setName] = useState(""),
    [address, setAddress] = useState(""),
    [point, setPoint] = useState<Point | null>(null),
    [busy, setBusy] = useState(false),
    [map, setMap] = useState(false);
  useEffect(() => () => onEditingChange?.(false), [onEditingChange]);
  function toggle(b: boolean) {
    setOpen(b);
    onEditingChange?.(b);
  }
  async function save() {
    await x.run(async () => {
      if (!point || !name.trim() || !address.trim())
        throw new Error("장소 이름과 위치, 주소를 입력해 주세요.");
      const p = await x.addStoragePlace({
        ...point,
        label: name.trim(),
        address: address.trim(),
        is_active: true,
      });
      onChange(String(p.id));
      toggle(false);
      setName("");
      setAddress("");
      setPoint(null);
    }, "내 위치에 저장하고 보관 장소로 선택했습니다.");
  }
  return (
    <View style={{ gap: 12 }}>
      <Chips
        disabled={x.busy}
        value={String(
          x.data.savedPlaces.find((p) => String(p.storageLocationId) === value)
            ?.id ?? "",
        )}
        onChange={(id) =>
          x.run(async () => {
            const p = await x.resolveStoragePlace(Number(id));
            onChange(String(p.id));
          })
        }
        values={x.data.savedPlaces
          .filter((p) => p.active !== false && p.place.visibility === "PUBLIC")
          .map((p) => ({ key: String(p.id), title: p.place.label }))}
      />
      {!open ? (
        <Button secondary disabled={x.busy} onPress={() => toggle(true)}>
          내 위치 추가
        </Button>
      ) : (
        <Card>
          <Text style={s.title}>새 위치</Text>
          <SavedPlacePicker
            social={x}
            visibility="PUBLIC"
            disabled={x.busy || busy || map}
            onSelect={(p) => {
              setName(p.label);
              setAddress(p.address ?? "");
              setPoint({ lat: p.lat, lon: p.lon });
            }}
          />
          <Field
            label="장소 이름"
            value={name}
            onChangeText={setName}
            maxLength={120}
          />
          <LocationSelector
            value={point}
            disabled={x.busy}
            onBusyChange={setBusy}
            onMapOpenChange={setMap}
            onChange={(p, a) => {
              setPoint(p);
              setAddress(a ?? "");
            }}
          />
          <Field
            label="주소"
            value={address}
            onChangeText={setAddress}
            editable={!busy}
            maxLength={500}
          />
          <Button disabled={x.busy || busy || map} onPress={save}>
            위치 저장 후 선택
          </Button>
          <Button
            secondary
            disabled={x.busy || busy}
            onPress={() => toggle(false)}
          >
            닫기
          </Button>
          {!!x.error && <Text style={s.muted}>{x.error}</Text>}
        </Card>
      )}
    </View>
  );
}
