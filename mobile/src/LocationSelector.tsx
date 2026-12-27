import React, { useEffect, useRef, useState } from "react";
import { ActivityIndicator, Platform, Text, View } from "react-native";
import { currentPosition, addressFor } from "./deviceLocation";
import MapCanvas from "./MapCanvas";
import {
  DEFAULT_MAP_CENTER,
  validPoint,
  type Point,
  type LocatedPoint,
} from "./locationModel";
import { Button, Card, Field, colors, Icon, s } from "./ui";
import { geocoder } from "./geocodingClient";
import type { PlaceMatch } from "./geocoding";

interface Props {
  value: Point | null;
  onChange: (point: Point, address?: string) => void;
  disabled?: boolean;
  onBusyChange?: (busy: boolean) => void;
  onMapOpenChange?: (open: boolean) => void;
  includeAddress?: boolean;
}
export function LocationSelector({
  value,
  onChange,
  disabled,
  onBusyChange,
  onMapOpenChange,
  includeAddress = true,
}: Props) {
  const [showMap, setShowMap] = useState(false);
  const [draft, setDraft] = useState<Point | null>(value);
  const [center, setCenter] = useState<Point>(value ?? DEFAULT_MAP_CENTER);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [hint, setHint] = useState("");
  const [accuracy, setAccuracy] = useState<LocatedPoint | null>(null);
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<PlaceMatch[]>([]);
  const [searched, setSearched] = useState(false);
  const [draftAddress, setDraftAddress] = useState<string | undefined>();
  const [addressMissing, setAddressMissing] = useState(false);
  const gpsAccuracy =
    value && accuracy?.lat === value.lat && accuracy.lon === value.lon
      ? accuracy.accuracy
      : null;
  const mounted = useRef(true);
  const lock = useRef(false);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);
  useEffect(() => {
    onMapOpenChange?.(showMap);
  }, [showMap, onMapOpenChange]);
  useEffect(
    () => () => {
      onMapOpenChange?.(false);
    },
    [onMapOpenChange],
  );
  async function select(
    job: () => Promise<Point>,
    source: "current" | "map" | "retry",
    knownAddress?: string,
  ) {
    if (lock.current || disabled) return;
    lock.current = true;
    setBusy(true);
    onBusyChange?.(true);
    setError("");
    setHint("");
    try {
      const point = await job();
      if (!mounted.current) return;
      if (!validPoint(point)) throw new Error("올바른 위치를 선택해 주세요.");
      setDraft(point);
      setCenter(point);
      let address = includeAddress ? knownAddress : undefined;
      let addressError = "";
      if (includeAddress && !address) {
        try {
          address = await addressFor(point);
        } catch (e) {
          addressError =
            e instanceof Error ? e.message : "주소를 불러오지 못했습니다.";
        }
      }
      if (!mounted.current) return;
      if (source !== "retry" || address) onChange(point, address);
      setAddressMissing(includeAddress && !address);
      setError(addressError);
      setHint(
        !includeAddress
          ? "검색 기준 위치를 선택했어요."
          : address
            ? "주소를 자동으로 입력했어요. 선택한 위치의 실제 주소와 맞는지 확인해 주세요."
            : "위치를 선택했지만 주소를 찾지 못했어요. 주소를 다시 찾거나 아래에서 입력해 주세요.",
      );
      setShowMap(false);
      if (source === "map") {
        setAccuracy(null);
      }
    } catch (e) {
      if (mounted.current)
        setError(
          e instanceof Error
            ? e.message
            : "위치를 확인하지 못했습니다. 다시 시도해 주세요.",
        );
    } finally {
      lock.current = false;
      if (mounted.current) {
        setBusy(false);
        onBusyChange?.(false);
      }
    }
  }
  async function search() {
    if (lock.current || disabled) return;
    lock.current = true;
    setBusy(true);
    onBusyChange?.(true);
    setError("");
    setResults([]);
    setSearched(false);
    try {
      const items = await geocoder.search(query);
      if (mounted.current) {
        setResults(items);
        setSearched(true);
      }
    } catch (e) {
      if (mounted.current)
        setError(e instanceof Error ? e.message : "주소 검색에 실패했습니다.");
    } finally {
      lock.current = false;
      if (mounted.current) {
        setBusy(false);
        onBusyChange?.(false);
      }
    }
  }
  return (
    <View style={{ gap: 12 }}>
      <Text style={s.title}>위치 선택</Text>
      <Text style={s.muted}>
        현재 위치를 가져오거나 지도에서 장소를 선택해 주세요.
      </Text>
      <Button
        secondary
        icon="locate-outline"
        disabled={busy || disabled}
        onPress={() =>
          select(async () => {
            const p = await currentPosition();
            if (mounted.current) setAccuracy(p);
            return p;
          }, "current")
        }
      >
        현재 위치 가져오기
      </Button>
      <Button
        secondary
        icon="map-outline"
        disabled={busy || disabled}
        onPress={() => {
          setDraft(value);
          setDraftAddress(undefined);
          setResults([]);
          setSearched(false);
          setCenter(value ?? DEFAULT_MAP_CENTER);
          setShowMap((v) => !v);
          setError("");
        }}
      >
        지도에서 위치 선택
      </Button>
      {busy && (
        <View style={s.row}>
          <ActivityIndicator color={colors.green} />
          <Text style={s.muted}>위치·주소 정보를 확인하고 있어요…</Text>
        </View>
      )}
      {!!error && (
        <Text accessibilityRole="alert" style={{ color: colors.red }}>
          {error}
        </Text>
      )}
      {showMap && (
        <View style={{ gap: 12 }}>
          <Field
            label="주소 또는 장소명 검색"
            placeholder="예: 서울역, 서울특별시 세종대로 110"
            value={query}
            editable={!busy && !disabled}
            maxLength={200}
            returnKeyType="search"
            onSubmitEditing={() => {
              void search();
            }}
            onChangeText={(text) => {
              setQuery(text);
              setResults([]);
              setSearched(false);
            }}
          />
          <Button
            icon="search-outline"
            disabled={busy || disabled || !query.trim()}
            onPress={search}
          >
            주소·장소 검색
          </Button>
          {searched && !results.length && (
            <Text style={s.muted}>
              검색 결과가 없습니다. 지역명과 함께 검색하거나 지도에서 직접
              선택해 주세요.
            </Text>
          )}
          {results.map((result) => (
            <Card key={result.id}>
              <Text style={s.title}>{result.title}</Text>
              <Text style={s.muted}>{result.address ?? "주소 정보 없음"}</Text>
              <Button
                secondary
                disabled={busy || disabled}
                onPress={() => {
                  setDraft(result);
                  setDraftAddress(result.address);
                  setCenter(result);
                  setResults([]);
                  setSearched(false);
                  setError("");
                }}
              >
                {result.title} 위치 선택
              </Button>
            </Card>
          ))}
          <Text style={s.muted}>
            지도를 이동·확대한 뒤 원하는 지점을 눌러 주세요. 선택한 위치는 확인
            버튼을 눌러 적용합니다.
          </Text>
          <MapCanvas
            center={center}
            selected={draft}
            disabled={busy || disabled}
            onSelect={(point) => {
              if (validPoint(point)) {
                setDraft(point);
                setDraftAddress(undefined);
                setError("");
              }
            }}
          />
          {draft && (
            <Text style={s.muted}>
              선택 지점 · {draft.lat.toFixed(6)}, {draft.lon.toFixed(6)}
            </Text>
          )}
          {!!draftAddress && (
            <Text style={s.body}>선택한 주소 · {draftAddress}</Text>
          )}
          <Button
            disabled={busy || disabled || !draft}
            onPress={() => {
              if (draft) void select(async () => draft, "map", draftAddress);
            }}
          >
            이 위치 사용
          </Button>
          <Button secondary disabled={busy} onPress={() => setShowMap(false)}>
            지도 선택 취소
          </Button>
          <Text style={s.muted}>
            {Platform.OS === "web"
              ? "지도: OpenStreetMap · 지도를 볼 때 지도 영역 정보가 지도 제공자에게 전달됩니다."
              : "지도: Android OpenStreetMap/Google Maps · iOS Apple Maps"}
          </Text>
        </View>
      )}
      {includeAddress && addressMissing && value && (
        <Button
          secondary
          disabled={busy || disabled}
          onPress={() => select(async () => value, "retry")}
        >
          주소 다시 찾기
        </Button>
      )}
      {value && (
        <View
          style={[
            s.row,
            { padding: 14, backgroundColor: colors.pale, borderRadius: 12 },
          ]}
        >
          <Icon name="checkmark-circle-outline" color={colors.green} />
          <View style={{ flex: 1 }}>
            <Text style={s.body}>위치가 선택되었어요</Text>
            <Text style={s.muted}>
              위도 {value.lat.toFixed(6)} · 경도 {value.lon.toFixed(6)}
              {gpsAccuracy != null
                ? ` · 정확도 약 ${Math.round(gpsAccuracy)}m`
                : ""}
            </Text>
          </View>
        </View>
      )}
      {!!hint && <Text style={s.muted}>{hint}</Text>}
      <Text style={s.muted}>
        주소·장소 검색 및 주소 확인: Photon / OpenStreetMap. 검색어와 주소를
        확인할 좌표가 주소 검색 서비스에 전달됩니다.
      </Text>
    </View>
  );
}
