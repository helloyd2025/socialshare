import React, { useMemo, useRef, useState } from "react";
import {
  ActivityIndicator,
  KeyboardAvoidingView,
  Platform,
  Pressable,
  RefreshControl,
  ScrollView,
  StyleSheet,
  Text,
  useWindowDimensions,
  View,
} from "react-native";
import { SafeAreaProvider, SafeAreaView } from "react-native-safe-area-context";
import { StatusBar } from "expo-status-bar";
import { useSocialShare } from "./src/useSocialShare";
import { Discover } from "./src/Discover";
import { Library, RegisterBook } from "./src/Library";
import { Transactions } from "./src/Transactions";
import { Profile } from "./src/Profile";
import { GraphDragHost } from "./src/GraphDragHost";
import { Button, Card, colors, Empty, Icon, s, Sheet } from "./src/ui";

const tabs = [
  { key: "discover", title: "책 찾기", icon: "compass-outline" },
  { key: "library", title: "내 서재", icon: "book-outline" },
  { key: "transactions", title: "거래", icon: "swap-horizontal-outline" },
  { key: "profile", title: "내 정보", icon: "person-outline" },
] as const;
function Shell() {
  const x = useSocialShare();
  const [tab, setTab] = useState<string>("discover");
  const [register, setRegister] = useState(false);
  const [notifications, setNotifications] = useState(false);
  const { width } = useWindowDimensions();
  const wide = width >= 900;
  const pageViewport = useRef<React.ComponentRef<typeof View>>(null);
  const [graphDragging, setGraphDragging] = useState(false);
  const dragHost = useMemo(
    () => ({
      setDragging: setGraphDragging,
      measureClip: (
        done: (rect: import("./src/graphDragModel").Rect | null) => void,
      ) => {
        if (!pageViewport.current) {
          done(null);
          return;
        }
        pageViewport.current.measureInWindow((x, y, width, height) =>
          done({ x, y, width, height }),
        );
      },
    }),
    [],
  );
  const blocked = x.mode === "live" && !x.token && tab !== "profile";
  const openRegister = () => {
    if (x.mode === "live" && !x.token) setTab("profile");
    else setRegister(true);
  };
  if (!x.ready)
    return (
      <View style={{ flex: 1, justifyContent: "center" }}>
        <ActivityIndicator color={colors.green} />
      </View>
    );
  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.bg }}>
      <StatusBar style="dark" />
      <KeyboardAvoidingView
        style={{ flex: 1 }}
        behavior={Platform.OS === "ios" ? "padding" : undefined}
      >
        <View style={a.top}>
          <View style={s.row}>
            <View style={a.logo}>
              <Icon name="book" color="white" size={22} />
            </View>
            <View>
              <Text style={a.brand}>
                socialshare<Text style={{ color: colors.orange }}>.</Text>
              </Text>
              {wide && (
                <Text style={[s.muted, { fontSize: 10, letterSpacing: 1.5 }]}>
                  BOOKS CONNECT US
                </Text>
              )}
            </View>
          </View>
          <View style={s.row}>
            {wide && <Text style={s.muted}>함께 읽는 우리 동네</Text>}
            <View
              style={[
                a.mode,
                x.mode === "live" && { backgroundColor: "#E8EEE5" },
              ]}
            >
              <View
                style={{
                  width: 5,
                  height: 5,
                  borderRadius: 3,
                  backgroundColor:
                    x.mode === "demo" ? colors.orange : colors.green,
                }}
              />
              <Text style={{ color: colors.green, fontSize: 11 }}>
                {x.mode === "demo" ? "DEMO" : "API"}
              </Text>
            </View>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={`알림 ${x.notices.length}개`}
              onPress={() => setNotifications(true)}
              style={{ padding: 10 }}
            >
              <Icon name="notifications-outline" />
              {x.notices.length > 0 && <View style={a.dot} />}
            </Pressable>
          </View>
        </View>
        <View style={{ flex: 1, flexDirection: wide ? "row" : "column" }}>
          {wide && (
            <View style={a.sidebar}>
              <Text style={a.menuLabel}>MY NEIGHBORHOOD</Text>
              {tabs.map((t) => (
                <Pressable
                  key={t.key}
                  accessibilityRole="tab"
                  accessibilityState={{ selected: tab === t.key }}
                  onPress={() => setTab(t.key)}
                  style={[
                    a.sideTab,
                    tab === t.key && { backgroundColor: colors.pale },
                  ]}
                >
                  <Icon
                    name={t.icon}
                    color={tab === t.key ? colors.green : colors.muted}
                  />
                  <Text
                    style={{
                      color: tab === t.key ? colors.green : colors.muted,
                      fontWeight: tab === t.key ? "700" : "400",
                    }}
                  >
                    {t.title}
                  </Text>
                </Pressable>
              ))}
              <Card
                style={{
                  marginTop: "auto",
                  backgroundColor: "#F0EEE5",
                  borderWidth: 0,
                }}
              >
                <Icon name="leaf-outline" color={colors.green} />
                <Text style={s.body}>책 한 권의{"\n"}다음 여정을 함께.</Text>
                <Text style={s.muted}>
                  Share a book.{"\n"}Start a connection.
                </Text>
              </Card>
              <Text style={[s.muted, { marginTop: 20, fontSize: 10 }]}>
                © SOCIALSHARE
              </Text>
            </View>
          )}
          <View ref={pageViewport} collapsable={false} style={{ flex: 1 }}>
            <GraphDragHost.Provider value={dragHost}>
              <ScrollView
                scrollEnabled={!graphDragging}
                key={`${tab}-${x.mode}-${x.actor}`}
                style={{ flex: 1 }}
                contentContainerStyle={{
                  padding: wide ? 40 : 20,
                  paddingBottom: 40,
                  width: "100%",
                  maxWidth: 1050,
                  alignSelf: "center",
                }}
                keyboardShouldPersistTaps="handled"
                refreshControl={
                  <RefreshControl
                    refreshing={x.busy}
                    onRefresh={() => x.run(() => x.load())}
                    tintColor={colors.green}
                  />
                }
              >
                <View
                  style={[
                    s.row,
                    { justifyContent: "space-between", marginBottom: 20 },
                  ]}
                >
                  <Text
                    style={{
                      fontSize: 10,
                      letterSpacing: 2,
                      color: colors.muted,
                      fontWeight: "600",
                    }}
                  >
                    YOUR NEIGHBORHOOD BOOKSHELF
                  </Text>
                  <Pressable
                    accessibilityRole="button"
                    accessibilityLabel="새로고침"
                    disabled={x.busy}
                    onPress={() => x.run(() => x.load())}
                    style={{ padding: 6 }}
                  >
                    {x.busy ? (
                      <ActivityIndicator color={colors.green} />
                    ) : (
                      <Icon
                        name="refresh-outline"
                        size={18}
                        color={colors.muted}
                      />
                    )}
                  </Pressable>
                </View>
                {x.mode === "demo" && (
                  <View style={a.demo}>
                    <Text style={{ fontSize: 12, color: "#83644A", flex: 1 }}>
                      둘러보기 모드 · 예시 데이터로 체험 중이에요
                    </Text>
                    <Pressable
                      accessibilityRole="button"
                      onPress={() => setTab("profile")}
                    >
                      <Text
                        style={{
                          fontSize: 12,
                          color: colors.green,
                          fontWeight: "700",
                        }}
                      >
                        API 연결 →
                      </Text>
                    </Pressable>
                  </View>
                )}
                {!!x.error && (
                  <View
                    accessibilityRole="alert"
                    style={[a.message, { backgroundColor: "#F9EAE7" }]}
                  >
                    <Text style={{ color: colors.red, lineHeight: 21 }}>
                      {x.error}
                    </Text>
                  </View>
                )}
                {!!x.success && (
                  <View
                    accessibilityRole="alert"
                    style={[a.message, { backgroundColor: colors.pale }]}
                  >
                    <Text style={{ color: colors.green, lineHeight: 21 }}>
                      {x.success}
                    </Text>
                  </View>
                )}
                {blocked ? (
                  <Empty
                    title="먼저 로그인해 주세요"
                    detail="내 정보에서 서버에 연결하고 로그인하면 실제 기능을 사용할 수 있어요."
                    action={
                      <Button onPress={() => setTab("profile")}>
                        로그인하러 가기
                      </Button>
                    }
                  />
                ) : (
                  <>
                    {tab === "discover" && (
                      <Discover social={x} openRegister={openRegister} />
                    )}
                    {tab === "library" && (
                      <Library social={x} onRegister={openRegister} />
                    )}
                    {tab === "transactions" && <Transactions social={x} />}
                    {tab === "profile" && <Profile social={x} />}
                  </>
                )}
              </ScrollView>
            </GraphDragHost.Provider>
          </View>
        </View>
        {!wide && (
          <View style={a.bottom}>
            {tabs.map((t) => (
              <Pressable
                key={t.key}
                accessibilityRole="tab"
                accessibilityLabel={t.title}
                accessibilityState={{ selected: tab === t.key }}
                onPress={() => setTab(t.key)}
                style={{
                  flex: 1,
                  alignItems: "center",
                  gap: 5,
                  paddingVertical: 12,
                }}
              >
                <Icon
                  name={t.icon}
                  color={tab === t.key ? colors.green : "#94998E"}
                />
                <Text
                  style={{
                    fontSize: 10,
                    color: tab === t.key ? colors.green : "#94998E",
                    fontWeight: tab === t.key ? "700" : "400",
                  }}
                >
                  {t.title}
                </Text>
              </Pressable>
            ))}
          </View>
        )}
        {register && (
          <RegisterBook social={x} onClose={() => setRegister(false)} />
        )}
        {notifications && (
          <Sheet title="이웃의 소식" onClose={() => setNotifications(false)}>
            <Text style={s.muted}>{x.noticeStatus}</Text>
            {x.mode === "demo" && (
              <Card>
                <Text style={s.title}>우리 동네 책장에 오신 걸 환영해요</Text>
                <Text style={s.muted}>
                  책 찾기에서 신청하고, 거래 탭에서 약속을 이어가 보세요.
                </Text>
              </Card>
            )}
            {x.notices.map((n, i) => (
              <Card key={n.eventId ?? i}>
                <Text style={s.title}>{n.content?.title ?? "거래 소식"}</Text>
                <Text style={s.body}>{n.message ?? n.type}</Text>
                <Text style={s.muted}>{n.type}</Text>
                <Button
                  secondary
                  onPress={() => {
                    setTab("transactions");
                    setNotifications(false);
                  }}
                >
                  거래 확인하기
                </Button>
              </Card>
            ))}
            {x.mode === "live" && !x.notices.length && (
              <Empty
                title="아직 새 소식이 없어요"
                detail="연결 중 수신한 알림이 표시됩니다. 과거 알림 조회는 현재 서버에서 지원하지 않습니다."
              />
            )}
          </Sheet>
        )}
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}
export default function App() {
  return (
    <SafeAreaProvider>
      <Shell />
    </SafeAreaProvider>
  );
}
const a = StyleSheet.create({
  top: {
    minHeight: 84,
    paddingHorizontal: 24,
    borderBottomWidth: 1,
    borderColor: colors.line,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    backgroundColor: "#FCFCF8",
  },
  logo: {
    width: 38,
    height: 38,
    backgroundColor: colors.green,
    borderRadius: 12,
    alignItems: "center",
    justifyContent: "center",
  },
  brand: {
    fontSize: 24,
    letterSpacing: -1,
    fontWeight: "800",
    color: colors.ink,
  },
  mode: {
    flexDirection: "row",
    gap: 6,
    alignItems: "center",
    backgroundColor: "#F5EBDC",
    borderRadius: 20,
    paddingHorizontal: 10,
    paddingVertical: 6,
  },
  dot: {
    position: "absolute",
    top: 7,
    right: 8,
    width: 7,
    height: 7,
    borderRadius: 4,
    backgroundColor: colors.orange,
  },
  sidebar: {
    width: 240,
    padding: 24,
    paddingTop: 40,
    borderRightWidth: 1,
    borderColor: colors.line,
    backgroundColor: "#FCFCF8",
    gap: 8,
  },
  menuLabel: {
    fontSize: 9,
    letterSpacing: 2,
    color: "#8A9185",
    marginBottom: 18,
  },
  sideTab: {
    flexDirection: "row",
    alignItems: "center",
    gap: 14,
    padding: 16,
    borderRadius: 12,
  },
  bottom: {
    flexDirection: "row",
    borderTopWidth: 1,
    borderColor: colors.line,
    backgroundColor: "#FCFCF8",
  },
  demo: {
    flexDirection: "row",
    gap: 10,
    backgroundColor: "#F2EBDD",
    padding: 13,
    borderRadius: 10,
    marginBottom: 24,
    alignItems: "center",
  },
  message: { padding: 16, borderRadius: 12, marginBottom: 20 },
});
