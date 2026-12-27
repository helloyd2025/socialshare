import React, { useRef } from "react";
import {
  PanResponder,
  Platform,
  Text,
  View,
  type PanResponderInstance,
  type ViewStyle,
} from "react-native";
import type { Point2 } from "./graphDragModel";
import { colors } from "./ui";
type Props = {
  bundle?: boolean;
  count: number;
  onBegin: (point: Point2) => void;
  onMove: (point: Point2) => void;
  onEnd: (point: Point2) => void;
  onCancel: () => void;
  onChoose: () => void;
};
export function BookDragHandle(props: Props) {
  const latest = useRef(props);
  latest.current = props;
  const responder = useRef<PanResponderInstance | null>(null),
    cancelled = useRef(false);
  if (!responder.current)
    responder.current = PanResponder.create({
      onStartShouldSetPanResponder: () => true,
      onMoveShouldSetPanResponder: () => true,
      onShouldBlockNativeResponder: () => true,
      onPanResponderTerminationRequest: () => false,
      onPanResponderGrant: (e) => {
        e.preventDefault();
        cancelled.current = false;
        latest.current.onBegin({
          x: e.nativeEvent.pageX,
          y: e.nativeEvent.pageY,
        });
      },
      onPanResponderStart: (_, g) => {
        if (g.numberActiveTouches > 1) {
          cancelled.current = true;
          latest.current.onCancel();
        }
      },
      onPanResponderMove: (e, g) => {
        e.preventDefault();
        if (g.numberActiveTouches > 1) {
          cancelled.current = true;
          latest.current.onCancel();
          return;
        }
        if (!cancelled.current)
          latest.current.onMove({
            x: e.nativeEvent.pageX,
            y: e.nativeEvent.pageY,
          });
      },
      onPanResponderRelease: (e) => {
        e.preventDefault();
        if (!cancelled.current)
          latest.current.onEnd({
            x: e.nativeEvent.pageX,
            y: e.nativeEvent.pageY,
          });
      },
      onPanResponderTerminate: () => {
        cancelled.current = true;
        latest.current.onCancel();
      },
    });
  return (
    <View
      {...responder.current.panHandlers}
      accessible
      accessibilityRole="button"
      accessibilityLabel={`선택한 ${props.count}권 ${props.bundle ? "묶음 " : ""}끌어서 이동`}
      accessibilityHint="위치 노드 위에 놓으세요. 새 위치 선택 버튼으로도 이동할 수 있어요."
      accessibilityActions={[{ name: "activate", label: "새 위치 선택" }]}
      onAccessibilityAction={() => latest.current.onChoose()}
      onAccessibilityTap={() => latest.current.onChoose()}
      style={[
        {
          height: 44,
          marginHorizontal: 8,
          marginBottom: 8,
          borderRadius: 8,
          backgroundColor: colors.green,
          alignItems: "center",
          justifyContent: "center",
        },
        Platform.OS === "web"
          ? ({
              touchAction: "none",
              cursor: "grab",
              userSelect: "none",
            } as unknown as ViewStyle)
          : null,
      ]}
    >
      <Text
        selectable={false}
        style={{ color: "white", fontSize: 12, fontWeight: "700" }}
      >
        ⠿ {props.count}권 끌어서 이동
      </Text>
    </View>
  );
}
