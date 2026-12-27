import React from "react";
import { Linking, Text, View } from "react-native";
import MapCanvas from "./MapCanvas";
import type { HandoffPlace } from "./types";
import { directionsUrl, publicWebUrl } from "./handoff";
import { Button, s } from "./ui";

export function LocationPreview({
  place,
  homepage,
  phone,
  run,
}: {
  place: HandoffPlace;
  homepage?: string;
  phone?: string;
  run: (job: () => Promise<void>) => unknown;
}) {
  const area = place.visibility === "AREA";
  const site = publicWebUrl(homepage);
  return (
    <View style={{ gap: 12 }}>
      <Text style={s.title}>{place.label}</Text>
      <Text style={s.body}>
        {area ? "대략적인 지역 · 실제 보관 위치가 아닙니다." : place.address}
      </Text>
      {!!place.availability && (
        <Text style={s.muted}>{place.availability}</Text>
      )}
      <MapCanvas
        center={place}
        selected={area ? null : place}
        area={place.area}
        readOnly
        onSelect={() => {}}
      />
      {area ? (
        <Text style={s.muted}>
          정확한 장소는 승인 후 상대방과 정해요. 장소가 제안되면 길찾기를 할 수
          있어요.
        </Text>
      ) : (
        <Button
          secondary
          onPress={() =>
            run(() =>
              Linking.openURL(directionsUrl(place.label, place.lat, place.lon)),
            )
          }
        >
          길찾기 (카카오맵)
        </Button>
      )}
      {site && (
        <Button secondary onPress={() => run(() => Linking.openURL(site))}>
          도서관 홈페이지
        </Button>
      )}
      {!!phone && (
        <Text selectable style={s.body}>
          문의: {phone}
        </Text>
      )}
    </View>
  );
}
