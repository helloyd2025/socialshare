import React from "react";
import { Text, View } from "react-native";
import type { Social } from "./useSocialShare";
import type { HandoffPlace } from "./types";
import { Chips, s } from "./ui";

export function SavedPlacePicker({
  social: x,
  visibility,
  onSelect,
  disabled,
}: {
  social: Social;
  visibility?: HandoffPlace["visibility"];
  onSelect: (p: HandoffPlace) => void;
  disabled?: boolean;
}) {
  const choices = x.data.savedPlaces
    .filter((p) => p.active !== false && p.place.visibility === "PUBLIC")
    .map((p) => ({ key: String(p.id), place: p.place }));
  if (!choices.length) return null;
  return (
    <View style={{ gap: 8 }}>
      <Text style={s.muted}>내 위치에서 선택</Text>
      <Chips
        value=""
        disabled={disabled}
        values={choices.map((p) => ({ key: p.key, title: p.place.label }))}
        onChange={(key) => onSelect(choices.find((p) => p.key === key)!.place)}
      />
    </View>
  );
}
