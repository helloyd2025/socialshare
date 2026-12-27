import React, { type ReactNode } from "react";
import {
  ActivityIndicator,
  Image,
  Modal,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
  type TextInputProps,
  type ViewStyle,
} from "react-native";
import Ionicons from "@expo/vector-icons/Ionicons";
import type { Book } from "./types";

export const colors = {
  bg: "#F7F6F2",
  paper: "#FFFFFF",
  ink: "#242F2C",
  muted: "#767D76",
  line: "#E7E8DF",
  green: "#304F43",
  pale: "#E8EEE5",
  orange: "#D87345",
  red: "#AC403A",
};
export function Icon({
  name,
  size = 22,
  color = colors.ink,
}: {
  name: keyof typeof Ionicons.glyphMap;
  size?: number;
  color?: string;
}) {
  return <Ionicons name={name} size={size} color={color} />;
}
export function Button({
  children,
  onPress,
  secondary,
  danger,
  disabled,
  icon,
}: {
  children: ReactNode;
  onPress: () => void;
  secondary?: boolean;
  danger?: boolean;
  disabled?: boolean;
  icon?: keyof typeof Ionicons.glyphMap;
}) {
  return (
    <Pressable
      accessibilityRole="button"
      disabled={disabled}
      onPress={onPress}
      style={({ pressed }) => [
        s.button,
        secondary && s.secondary,
        danger && s.danger,
        (disabled || pressed) && { opacity: 0.5 },
      ]}
    >
      {icon && (
        <Icon
          name={icon}
          size={18}
          color={secondary ? colors.green : "white"}
        />
      )}
      <Text
        style={[
          s.buttonText,
          secondary && { color: colors.green },
          danger && secondary && { color: colors.red },
        ]}
      >
        {children}
      </Text>
    </Pressable>
  );
}
export function Field({ label, ...props }: TextInputProps & { label: string }) {
  return (
    <View style={{ gap: 8 }}>
      <Text style={s.fieldLabel}>{label}</Text>
      <TextInput
        placeholderTextColor="#9A9D95"
        accessibilityLabel={label}
        autoCapitalize="none"
        {...props}
        style={[
          s.input,
          props.multiline && { minHeight: 90, textAlignVertical: "top" },
          props.style,
        ]}
      />
    </View>
  );
}
export function Chips({
  values,
  value,
  onChange,
  disabled,
}: {
  values: { key: string; title: string }[];
  value: string;
  onChange: (s: string) => void;
  disabled?: boolean;
}) {
  return (
    <View style={s.chips}>
      {values.map((v) => (
        <Pressable
          accessibilityRole="button"
          accessibilityState={{ selected: value === v.key }}
          key={v.key}
          disabled={disabled}
          onPress={() => onChange(v.key)}
          style={[s.chip, v.key === value && s.chipActive]}
        >
          <Text style={[s.chipText, v.key === value && { color: "white" }]}>
            {v.title}
          </Text>
        </Pressable>
      ))}
    </View>
  );
}
export function Card({
  children,
  style,
}: {
  children: ReactNode;
  style?: ViewStyle;
}) {
  return <View style={[s.card, style]}>{children}</View>;
}
export function Badge({
  children,
  warm = false,
}: {
  children: ReactNode;
  warm?: boolean;
}) {
  return (
    <View style={[s.badge, warm && { backgroundColor: "#FAEDE2" }]}>
      <Text style={[s.badgeText, warm && { color: "#99552C" }]}>
        {children}
      </Text>
    </View>
  );
}
export function Heading({
  title,
  sub,
  right,
}: {
  title: string;
  sub?: string;
  right?: ReactNode;
}) {
  return (
    <View
      style={[s.row, { justifyContent: "space-between", marginBottom: 20 }]}
    >
      <View style={{ flex: 1, gap: 6 }}>
        <Text style={s.heading}>{title}</Text>
        {sub && <Text style={s.muted}>{sub}</Text>}
      </View>
      {right}
    </View>
  );
}
export function Empty({
  title,
  detail,
  action,
}: {
  title: string;
  detail: string;
  action?: ReactNode;
}) {
  return (
    <Card style={{ alignItems: "center", paddingVertical: 40 }}>
      <Icon name="book-outline" size={36} color={colors.muted} />
      <Text style={[s.title, { marginTop: 16 }]}>{title}</Text>
      <Text style={[s.muted, { textAlign: "center", marginVertical: 12 }]}>
        {detail}
      </Text>
      {action}
    </Card>
  );
}
const palettes = [
  ["#D9D8B3", "#354B42"],
  ["#EBD8C2", "#714832"],
  ["#8CABA7", "#233E42"],
  ["#D2C2B8", "#5B3F39"],
  ["#E7C785", "#58462B"],
  ["#596B61", "#F4EDD9"],
];
export function Cover({
  book,
  small = false,
}: {
  book: Book;
  small?: boolean;
}) {
  const [failed, setFailed] = React.useState(false);
  const n =
    Array.from(book.isbn13 ?? book.title).reduce(
      (a, c) => a + c.charCodeAt(0),
      0,
    ) % palettes.length;
  const [bg, fg] = palettes[n];
  const uri = book.image || book.imageURL;
  const dims = { width: small ? 64 : 126, height: small ? 90 : 174 };
  if (uri && !failed && /^https?:\/\//.test(uri))
    return (
      <Image
        source={{ uri }}
        accessibilityLabel={`${book.title} 표지`}
        onError={() => setFailed(true)}
        style={[dims, { borderRadius: 5 }]}
        resizeMode="cover"
      />
    );
  return (
    <View
      accessibilityLabel={`${book.title} 표지 대체 디자인`}
      style={[dims, s.cover, { backgroundColor: bg }]}
    >
      <View style={s.spine} />
      <Text
        style={{
          fontSize: small ? 8 : 10,
          letterSpacing: 2,
          color: fg,
          opacity: 0.6,
        }}
      >
        SOCIALSHARE
      </Text>
      <Text
        numberOfLines={4}
        style={{
          fontSize: small ? 15 : 23,
          fontWeight: "700",
          color: fg,
          lineHeight: small ? 20 : 30,
        }}
      >
        {book.title}
      </Text>
      <View
        style={{ height: 1, backgroundColor: fg, opacity: 0.3, width: "50%" }}
      />
      <Text numberOfLines={1} style={{ color: fg, fontSize: small ? 8 : 10 }}>
        {book.author}
      </Text>
    </View>
  );
}
export function Sheet({
  title,
  onClose,
  children,
  busy = false,
}: {
  title: string;
  onClose: () => void;
  children: ReactNode;
  busy?: boolean;
}) {
  return (
    <Modal
      visible
      transparent
      animationType="slide"
      onRequestClose={() => {
        if (!busy) onClose();
      }}
    >
      <View style={s.overlay}>
        <View style={s.sheet}>
          <View
            style={[
              s.row,
              {
                justifyContent: "space-between",
                padding: 24,
                borderBottomWidth: 1,
                borderColor: colors.line,
              },
            ]}
          >
            <Text style={s.heading}>{title}</Text>
            <Pressable
              accessibilityLabel="닫기"
              accessibilityRole="button"
              disabled={busy}
              onPress={onClose}
              style={{ padding: 8 }}
            >
              <Icon name="close" />
            </Pressable>
          </View>
          <ScrollView
            keyboardShouldPersistTaps="handled"
            contentContainerStyle={{ padding: 24, gap: 20 }}
          >
            {children}
            {busy && (
              <ActivityIndicator
                color={colors.green}
                accessibilityLabel="처리 중"
              />
            )}
          </ScrollView>
        </View>
      </View>
    </Modal>
  );
}
export const s = StyleSheet.create({
  row: { flexDirection: "row", alignItems: "center", gap: 12 },
  heading: {
    fontSize: 24,
    fontWeight: "700",
    color: colors.ink,
    letterSpacing: -0.8,
  },
  title: { fontSize: 17, fontWeight: "700", color: colors.ink, lineHeight: 25 },
  body: { fontSize: 14, color: colors.ink, lineHeight: 23 },
  muted: { fontSize: 13, color: colors.muted, lineHeight: 21 },
  section: { marginTop: 28 },
  card: {
    backgroundColor: colors.paper,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 18,
    padding: 20,
    gap: 12,
  },
  button: {
    minHeight: 46,
    paddingVertical: 12,
    paddingHorizontal: 18,
    backgroundColor: colors.green,
    borderRadius: 12,
    alignItems: "center",
    justifyContent: "center",
    flexDirection: "row",
    gap: 8,
  },
  secondary: { backgroundColor: colors.pale },
  danger: { backgroundColor: colors.red },
  buttonText: { fontSize: 14, fontWeight: "600", color: "white" },
  fieldLabel: { fontSize: 13, fontWeight: "600", color: colors.ink },
  input: {
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 12,
    paddingHorizontal: 16,
    paddingVertical: 13,
    backgroundColor: "#FAFBF8",
    fontSize: 15,
    color: colors.ink,
    minHeight: 48,
  },
  chips: { flexDirection: "row", flexWrap: "wrap", gap: 8 },
  chip: {
    paddingHorizontal: 16,
    paddingVertical: 10,
    borderRadius: 24,
    backgroundColor: "#EDEFE8",
  },
  chipActive: { backgroundColor: colors.green },
  chipText: { fontSize: 13, color: colors.muted, fontWeight: "600" },
  badge: {
    alignSelf: "flex-start",
    borderRadius: 6,
    paddingHorizontal: 9,
    paddingVertical: 5,
    backgroundColor: colors.pale,
  },
  badgeText: { fontSize: 11, fontWeight: "700", color: colors.green },
  cover: {
    padding: 14,
    justifyContent: "space-between",
    borderRadius: 4,
    overflow: "hidden",
    boxShadow: "3px 5px 8px #00000013",
  },
  spine: {
    position: "absolute",
    top: 0,
    bottom: 0,
    left: 4,
    width: 2,
    backgroundColor: "#ffffff44",
  },
  overlay: {
    flex: 1,
    backgroundColor: "#17251F88",
    justifyContent: "flex-end",
    alignItems: "center",
  },
  sheet: {
    width: "100%",
    maxWidth: 640,
    maxHeight: "92%",
    backgroundColor: colors.bg,
    borderTopLeftRadius: 24,
    borderTopRightRadius: 24,
    overflow: "hidden",
    paddingBottom: 24,
  },
});
