import { createContext } from "react";
import type { Rect } from "./graphDragModel";
export const GraphDragHost = createContext<{
  setDragging: (value: boolean) => void;
  measureClip: (done: (rect: Rect | null) => void) => void;
}>({ setDragging: () => {}, measureClip: (done) => done(null) });
