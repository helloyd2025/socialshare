import React, { useEffect, useState } from "react";
import { Image, Text, View } from "react-native";
import { DEMO_ONLY, type Social } from "./useSocialShare";
import { PlaceGraph } from "./PlaceGraph";
import { SavedPlacesManager } from "./SavedPlacesManager";
import {
  Badge,
  Button,
  Card,
  Chips,
  colors,
  Field,
  Heading,
  Icon,
  s,
  Sheet,
} from "./ui";

export function Profile({ social: x }: { social: Social }) {
  const [url, setUrl] = useState(x.base);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [name, setName] = useState("");
  const [authMode, setAuthMode] = useState("login");
  const [preAuth, setPreAuth] = useState("");
  const [code, setCode] = useState("");
  const [security, setSecurity] = useState(false);
  const [setup, setSetup] = useState<{
    secret: string;
    qrCodeUri: string;
  } | null>(null);
  const [newPassword, setNewPassword] = useState("");
  const [disableConfirm, setDisableConfirm] = useState(false);
  const [settingsError, setSettingsError] = useState("");
  useEffect(() => {
    setSetup(null);
    setSecurity(false);
    setPassword("");
    setNewPassword("");
    setCode("");
    setPreAuth("");
  }, [x.token, x.base, x.mode]);
  async function connect() {
    await x.run(async () => {
      setPreAuth("");
      setPassword("");
      await x.switchMode("live", url);
    });
  }
  async function authenticate() {
    await x.run(async () => {
      if (preAuth) {
        if (!/^\d{6}$/.test(code))
          throw new Error("인증 앱의 6자리 코드를 입력해 주세요.");
        const response = await x.api.twoFactor(code, preAuth);
        await x.accept(response.accessToken);
        setPreAuth("");
        setCode("");
        setPassword("");
      } else {
        if (!email.trim() || !email.includes("@") || !password)
          throw new Error("이메일과 비밀번호를 입력해 주세요.");
        if (authMode === "signup" && !name.trim())
          throw new Error("이름을 입력해 주세요.");
        const response =
          authMode === "signup"
            ? await x.api.signup(email.trim(), name.trim(), password)
            : await x.api.login(email.trim(), password);
        if (response.requiresTwoFactor && response.preAuthToken) {
          setPreAuth(response.preAuthToken);
          setPassword("");
        } else {
          await x.accept(response.accessToken);
          setPassword("");
        }
      }
    }, "로그인 단계를 처리했습니다.");
  }
  return (
    <>
      <Heading title="나와 나의 책장" sub="함께 나누기 위한 작은 준비" />
      <Card>
        <View style={s.row}>
          <View
            style={{
              width: 56,
              height: 56,
              borderRadius: 28,
              backgroundColor: colors.pale,
              alignItems: "center",
              justifyContent: "center",
            }}
          >
            <Icon name="person-outline" color={colors.green} size={28} />
          </View>
          <View style={{ flex: 1 }}>
            <Text style={s.title}>
              {x.mode === "demo"
                ? "책을 나누는 이웃"
                : x.token
                  ? `사용자 #${x.actor}`
                  : "반가워요, 이웃님"}
            </Text>
            <Text style={s.muted}>
              {x.mode === "demo"
                ? "데모로 우리 동네 책장을 둘러보세요."
                : x.token
                  ? "API에 연결되어 있습니다."
                  : "로그인하고 책으로 연결되어 보세요."}
            </Text>
          </View>
        </View>
        <Badge>{x.mode === "demo" ? "데모 모드" : "실제 API 모드"}</Badge>
      </Card>
      <View style={s.section}>
        <Heading
          title={DEMO_ONLY ? "데모 체험" : "연결 설정"}
          sub={
            DEMO_ONLY
              ? "PC나 서버 없이 예제 데이터로 체험합니다."
              : "데모와 실제 서버 데이터를 전환할 수 있어요."
          }
        />
        <Card>
          {!DEMO_ONLY && (
            <>
              <Field
                label="API 서버 주소"
                value={url}
                onChangeText={setUrl}
                placeholder="http://192.168.0.10:8080"
                autoCorrect={false}
                keyboardType="url"
              />
              <Text style={s.muted}>
                휴대폰에서는 PC의 LAN 주소, Android 에뮬레이터에서는 10.0.2.2를
                사용하세요. 실제 서비스에서는 HTTPS 주소를 사용하세요.
              </Text>
              <Button disabled={x.busy} onPress={connect}>
                이 서버에 연결
              </Button>
            </>
          )}
          <Button
            secondary
            disabled={x.busy}
            onPress={() =>
              x.run(async () => {
                setPreAuth("");
                setSetup(null);
                await x.switchMode("demo");
              })
            }
          >
            데모 다시 시작
          </Button>
        </Card>
      </View>
      {x.mode === "live" && !x.token && (
        <Card style={{ marginTop: 20 }}>
          <Chips
            values={[
              { key: "login", title: "로그인" },
              { key: "signup", title: "회원가입" },
            ]}
            value={authMode}
            onChange={(v) => {
              setAuthMode(v);
              setPreAuth("");
            }}
          />
          {preAuth ? (
            <>
              <Text style={s.body}>인증 앱에 표시된 코드를 입력해 주세요.</Text>
              <Field
                label="2단계 인증 코드"
                value={code}
                onChangeText={setCode}
                maxLength={6}
                keyboardType="number-pad"
              />
            </>
          ) : (
            <>
              {authMode === "signup" && (
                <Field
                  label="이름"
                  value={name}
                  onChangeText={setName}
                  autoComplete="name"
                />
              )}
              <Field
                label="이메일"
                value={email}
                onChangeText={setEmail}
                autoComplete="email"
                keyboardType="email-address"
              />
              <Field
                label="비밀번호"
                value={password}
                onChangeText={setPassword}
                secureTextEntry
                autoComplete={
                  authMode === "signup" ? "new-password" : "current-password"
                }
              />
            </>
          )}
          <Button disabled={x.busy} onPress={authenticate}>
            {preAuth
              ? "인증 완료"
              : authMode === "signup"
                ? "가입하기"
                : "로그인"}
          </Button>
        </Card>
      )}
      {(x.mode === "demo" || x.token) && (
        <>
          <PlaceGraph social={x} />
          <SavedPlacesManager social={x} />
          {x.mode === "live" && (
            <Card style={{ marginTop: 24 }}>
              <Text style={s.title}>계정 관리</Text>
              <Button
                secondary
                onPress={() => {
                  setSetup(null);
                  setCode("");
                  setSettingsError("");
                  setSecurity(true);
                }}
              >
                비밀번호 및 2단계 인증
              </Button>
              <Button
                secondary
                disabled={x.busy}
                onPress={() =>
                  x.run(async () => {
                    const response = await x.api.refresh();
                    await x.accept(response.accessToken);
                  }, "세션을 갱신했습니다.")
                }
              >
                세션 갱신
              </Button>
              <Button
                secondary
                disabled={x.busy}
                onPress={() =>
                  x.run(async () => {
                    setSetup(null);
                    await x.logout();
                  }, "이 기기의 로그인 정보를 지웠습니다.")
                }
              >
                기기에서 로그아웃
              </Button>
              <Text style={s.muted}>
                현재 서버에는 로그아웃·토큰 폐기 API가 없습니다. 이 기기의 접근
                토큰을 지우며, 서버의 갱신 쿠키는 만료까지 남을 수 있습니다.
              </Text>
            </Card>
          )}
        </>
      )}
      <Card style={{ marginTop: 24, backgroundColor: "#EFECE1" }}>
        <Text style={s.title}>한 권의 책, 또 하나의 연결</Text>
        <Text style={s.muted}>SocialShare · 함께 읽는 우리 동네</Text>
      </Card>
      {security && (
        <Sheet
          title="계정 보안"
          onClose={() => {
            setSecurity(false);
            setSetup(null);
            setPassword("");
            setNewPassword("");
            setCode("");
          }}
          busy={x.busy}
        >
          <Text style={s.title}>비밀번호 변경</Text>
          <Field
            label="현재 비밀번호"
            value={password}
            onChangeText={setPassword}
            secureTextEntry
          />
          <Field
            label="새 비밀번호"
            value={newPassword}
            onChangeText={setNewPassword}
            secureTextEntry
          />
          <Button
            disabled={x.busy}
            onPress={() =>
              x.run(async () => {
                if (!password || !newPassword)
                  throw new Error(
                    "현재 비밀번호와 새 비밀번호를 입력해 주세요.",
                  );
                await x.api.request("/auth/pass/update", "PATCH", {
                  currentPassword: password,
                  newPassword,
                });
                setPassword("");
                setNewPassword("");
                setSettingsError("비밀번호를 변경했습니다.");
              })
            }
          >
            비밀번호 변경
          </Button>
          <Text style={s.title}>2단계 인증</Text>
          <Button
            secondary
            disabled={x.busy}
            onPress={() =>
              x.run(async () => {
                setSetup(await x.api.request("/auth/2fa/setup", "POST"));
                setSettingsError("");
              })
            }
          >
            인증 앱 연결 준비
          </Button>
          {setup && (
            <>
              <Text style={s.muted}>
                인증 앱에서 QR을 스캔하거나 아래 키를 입력하세요. 인증 코드를
                확인해야 설정이 완료됩니다.
              </Text>
              {setup.qrCodeUri.startsWith("data:image/") && (
                <Image
                  source={{ uri: setup.qrCodeUri }}
                  accessibilityLabel="2단계 인증 설정 QR 코드"
                  style={{ width: 220, height: 220, alignSelf: "center" }}
                />
              )}
              <Text selectable style={s.body}>
                {setup.secret}
              </Text>
              <Field
                label="인증 코드 (6자리)"
                value={code}
                onChangeText={setCode}
                keyboardType="number-pad"
                maxLength={6}
              />
              <Button
                disabled={x.busy}
                onPress={() =>
                  x.run(async () => {
                    if (!/^\d{6}$/.test(code))
                      throw new Error("6자리 인증 코드를 입력해 주세요.");
                    await x.api.request("/auth/2fa/verify", "POST", { code });
                    setSetup(null);
                    setCode("");
                    setSettingsError("2단계 인증을 활성화했습니다.");
                  })
                }
              >
                인증 코드 확인
              </Button>
            </>
          )}
          {disableConfirm ? (
            <Card>
              <Text style={s.body}>2단계 인증을 해제할까요?</Text>
              <Button
                danger
                disabled={x.busy}
                onPress={() =>
                  x.run(async () => {
                    await x.api.request("/auth/2fa/disable", "POST");
                    setDisableConfirm(false);
                    setSetup(null);
                    setSettingsError("2단계 인증을 해제했습니다.");
                  })
                }
              >
                해제 확인
              </Button>
            </Card>
          ) : (
            <Button secondary onPress={() => setDisableConfirm(true)}>
              2단계 인증 해제
            </Button>
          )}
          {!!settingsError && <Text style={s.body}>{settingsError}</Text>}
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
