import {
  useContext,
  useEffect,
  useRef,
  useState,
  type ComponentRef,
} from "react";
import {
  AppState,
  Platform,
  ScrollView,
  View,
  useWindowDimensions,
} from "react-native";
import { GraphDragHost } from "./GraphDragHost";
import {
  dragFrame,
  dropTarget,
  edgeScroll,
  movedEnough,
  type Point2,
  type Rect,
  type DropTarget,
} from "./graphDragModel";
type Options = {
  enabled: boolean;
  count: number;
  selectionKey: string;
  content: { width: number; height: number };
  targets: DropTarget[];
  onDrop: (id: number) => void;
  onInvalid: () => void;
};
type DragView = {
  pointer: Point2;
  viewport: Rect;
  clip: Rect;
  hover: number | null;
  count: number;
};
type Session = {
  start: Point2;
  pointer: Point2;
  frame: { viewport: Rect; clip: Rect } | null;
  host: Rect | null;
  measured: Rect | null;
  targets: DropTarget[];
  content: Options["content"];
  count: number;
  selectionKey: string;
  raf: number;
};
export function useGraphDrag(options: Options) {
  const latest = useRef(options);
  latest.current = options;
  const host = useContext(GraphDragHost),
    hostRef = useRef(host);
  hostRef.current = host;
  const dimensions = useWindowDimensions();
  const windowRef = useRef(dimensions);
  windowRef.current = dimensions;
  const viewportRef = useRef<ComponentRef<typeof View>>(null),
    xScrollRef = useRef<ComponentRef<typeof ScrollView>>(null),
    yScrollRef = useRef<ComponentRef<typeof ScrollView>>(null);
  const scroll = useRef<Point2>({ x: 0, y: 0 }),
    session = useRef<Session | null>(null),
    ignoreClickUntil = useRef(0);
  const [drag, setDrag] = useState<DragView | null>(null);
  function stop() {
    const current = session.current;
    session.current = null;
    if (current?.raf) cancelAnimationFrame(current.raf);
    if (current) ignoreClickUntil.current = Date.now() + 350;
    setDrag(null);
    hostRef.current.setDragging(false);
  }
  function begin(pointer: Point2) {
    if (!latest.current.enabled || !latest.current.count) return;
    stop();
    const active: Session = {
      start: pointer,
      pointer,
      frame: null,
      host: null,
      measured: null,
      targets: latest.current.targets,
      content: latest.current.content,
      count: latest.current.count,
      selectionKey: latest.current.selectionKey,
      raf: 0,
    };
    session.current = active;
    hostRef.current.setDragging(true);
    function ready() {
      if (session.current !== active || !active.measured || !active.host)
        return;
      active.frame = dragFrame(active.measured, active.host);
      if (!active.frame) {
        stop();
        return;
      }
      function tick() {
        if (session.current !== active || !active.frame) return;
        const { viewport, clip } = active.frame,
          p = active.pointer;
        if (
          p.x >= clip.x &&
          p.x < clip.x + clip.width &&
          p.y >= clip.y &&
          p.y < clip.y + clip.height
        ) {
          const x = edgeScroll(
              p.x,
              clip.x,
              clip.width,
              scroll.current.x,
              active.content.width,
              viewport.width,
            ),
            y = edgeScroll(
              p.y,
              clip.y,
              clip.height,
              scroll.current.y,
              active.content.height,
              viewport.height,
            );
          if (x !== scroll.current.x) {
            scroll.current.x = x;
            xScrollRef.current?.scrollTo({ x, animated: false });
          }
          if (y !== scroll.current.y) {
            scroll.current.y = y;
            yScrollRef.current?.scrollTo({ y, animated: false });
          }
        }
        const hover = dropTarget(
          p,
          viewport,
          clip,
          scroll.current,
          active.targets,
        );
        setDrag((old) =>
          old &&
          old.pointer.x === p.x &&
          old.pointer.y === p.y &&
          old.hover === hover
            ? old
            : { pointer: { ...p }, viewport, clip, hover, count: active.count },
        );
        active.raf = requestAnimationFrame(tick);
      }
      tick();
    }
    hostRef.current.measureClip((rect) => {
      if (session.current !== active) return;
      active.host = rect ?? {
        x: 0,
        y: 0,
        width: windowRef.current.width,
        height: windowRef.current.height,
      };
      ready();
    });
    viewportRef.current?.measureInWindow((x, y, width, height) => {
      if (session.current !== active) return;
      active.measured = {
        x: x + 1,
        y: y + 1,
        width: width - 2,
        height: height - 2,
      };
      ready();
    });
  }
  function move(pointer: Point2) {
    if (session.current) session.current.pointer = pointer;
  }
  function end(pointer: Point2) {
    const active = session.current;
    const id =
      active?.frame &&
      movedEnough(active.start, pointer) &&
      active.selectionKey === latest.current.selectionKey
        ? dropTarget(
            pointer,
            active.frame.viewport,
            active.frame.clip,
            scroll.current,
            active.targets,
          )
        : null;
    const moved = !!active && movedEnough(active.start, pointer);
    stop();
    if (id != null) latest.current.onDrop(id);
    else if (moved) latest.current.onInvalid();
  }
  useEffect(() => {
    if (!options.enabled) stop();
  }, [options.enabled]);
  useEffect(() => {
    stop();
  }, [dimensions.width, dimensions.height, options.selectionKey]);
  useEffect(() => {
    const background = AppState.addEventListener("change", (state) => {
      if (state !== "active") stop();
    });
    const nativeBlur =
      Platform.OS === "android"
        ? AppState.addEventListener("blur", stop)
        : null;
    const escape = (event: KeyboardEvent) => {
      if (event.key === "Escape") stop();
    };
    if (Platform.OS === "web" && typeof window !== "undefined") {
      window.addEventListener("blur", stop);
      window.addEventListener("keydown", escape);
    }
    return () => {
      background?.remove();
      nativeBlur?.remove();
      if (Platform.OS === "web" && typeof window !== "undefined") {
        window.removeEventListener("blur", stop);
        window.removeEventListener("keydown", escape);
      }
    };
  }, []);
  useEffect(
    () => () => {
      const active = session.current;
      session.current = null;
      if (active?.raf) cancelAnimationFrame(active.raf);
      hostRef.current.setDragging(false);
    },
    [],
  );
  return {
    drag,
    viewportRef,
    xScrollRef,
    yScrollRef,
    begin,
    move,
    end,
    cancel: stop,
    ignoreClickUntil,
    onScrollX: (x: number) => {
      scroll.current.x = x;
    },
    onScrollY: (y: number) => {
      scroll.current.y = y;
    },
  };
}
