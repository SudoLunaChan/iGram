# iGram Spike — Behavior & Constants SPEC (for native Android implementation)

Provenance: every value below was extracted from Telegram-iOS @ `4334a025cfdfcbf10ed5d98d5f07914797e7c19f`
(2026-11-30) and validated by an interactive spike (`/root/projects/igram-spike`, disposable harness — do not extend).
Units are iOS points = Android dp unless noted. Velocity unit in physics: **pt/ms**.

## 1. Theme — Day Classic (DefaultDayPresentationTheme.swift)

| Token | Value |
|---|---|
| incoming bubble fill | `#ffffff` |
| outgoing bubble fill | `#e1ffc7` |
| bubble stroke (both) | `rgba(0,0,0,0.2)` |
| incoming highlighted fill | `#d9f4ff` |
| outgoing highlighted fill | `#baff93` |
| primary text | `#000000` |
| incoming secondary (time) | `#77828c` |
| outgoing secondary (time) | `rgba(0,140,9,0.8)` |
| outgoing check | `#19c700` (media: `#ffffff`) |
| link | `#004bad` |
| accent | `#0088ff` |
| nav glass | `rgba(242,242,242,0.9)` + blur |
| nav separator | `#c8c7cc` |
| input panel glass | `rgba(242,242,242,0.9)` + blur |
| input field | `rgba(255,255,255,0.8)`, stroke `rgba(0,0,0,0.1)` |
| placeholder | `rgba(0,0,0,0.4)` |
| input icons | `rgba(0,0,0,0.5)` |
| date pill fill | `rgba(0,0,0,0.2)` (+ blur), text `#ffffff` |
| wallpaper gradient | `#dbddbb → #6ba587 → #d5d88d → #88b884` (pattern asset is server-side, not in repo) |
| online dot | `#4cc91f` |

## 2. Layout (ChatMessageItemCommon.swift, `compact`)

- bubble edge inset: **3** (screen edge → bubble frame)
- row spacing: **2.33** (`2 + 1/scale`), merged rows: **0**
- bubble min size: **40 × 35**
- max bubble width (width ≤ 500): **W − 36**; wider: 85% fill factor
- text insets: top **6.33**, bottom **5.67**, sides **11**; plus **6** tail column on the tail side
  (outgoing: right total 17; incoming: left total 17 — `bubble.contentInsets.left = 6`)
- image insets: 2/2/2/2; image corner radius **15** (merged side **7**); image max 300×380, min 170×74
- date header height: **34**; pill height 25, radius 12.5
- avatar inset: 38

## 3. Bubble geometry (ChatMessageBubbleImages.swift `messageBubbleImage`)

The source renders a 43×37pt bitmap and stretch-draws it at `frame.insetBy(-1,-1)` with
`stretchableImage(leftCap:18, topCap:18)`. Drawing the identical path at final size is exact
(the stretch column is uniform). Nine-slice map, canvas coords (canvas = frame+2):

```
mx(x) = x ≤ 18 ? x : x + W − 41        my(y) = y ≤ 18 ? y : y + H − 35
```

Form space (33×33 at image (2,2)); image space = form + 2:
- body: image x 2..35, y 2..35, corner radii per merge state (below)
- tail lens (only when radius ≥ 14 and tail drawn): bottom ellipse form (24,16,27,17);
  quad from (24,24.5) ctrl (24,33) → (37.5,33); quad ctrl (51,33) → (51,24.5)
- notch cut: ellipse form (33,14,23,21), center (44.5,24.5), rx 11.5, ry 10.5
  (inside bottom-right cap → drawn 1:1, never stretched)
- connector rect: form (16.5,16) size 16.5×9
- outline: stroked path, width **`1/scale + 0.25`** pt (0.583 @3x), color `rgba(0,0,0,0.2)`,
  path expanded outward by borderOffset (−0.125 @3x); vertical seam at body right edge
  from y=18.5 (image) to lens midY; notch lower arc and lens lower arc stroked

Corner radii by merge state (outgoing; incoming = horizontal mirror):

| state | tl | tr | bl | br | tail |
|---|---|---|---|---|---|
| single (`.none`) | 16 | 16 | 16 | 16 | ✓ |
| first (`.top(false)`) | 16 | 16 | 16 | 8 | ✗ |
| middle (`.both`) | 16 | 8 | 16 | 8 | ✗ |
| last (`.bottom`) | 16 | 8 | 16 | 16 | ✓ |
| side (`.side`) | 16 | 16 | 8 | 8 | ✗ |

Main radius 16, auxiliary 8 (`PresentationChatBubbleSettings.default`).

**Merge rule** (ChatMessageMergeFingerprint.swift): same chat + same author + same direction +
Δt < **600 s**. Voice messages always break the run (media merge style). Reactions are a
separate footer row under the bubble (height 25, pill radius 12.5).

## 4. Text & timestamp (TextNodeLayoutGenerator trailing content)

- message font 17, line-height ≈ 20.3, tracking −0.36; time font 11
- timestamp appended to the **last text line** with ≈5pt gap when it fits;
  otherwise it drops to its own line, right-aligned, above the bottom inset
  (text is never re-broken)
- outgoing time color `rgba(0,140,9,0.8)`, incoming `#77828c`; checks `#19c700` (sent→read transitions)

## 5. Nav bar & input panel (ChatTextInputPanelNode.swift)

- status bar = safe-area; nav row 44; title 17 semibold, subtitle 13 accent; chevron back 23pt;
  search + ellipsis right; glass always visible (`rgba(242,242,242,0.9)` + blur 22)
- input panel: internal insets (5,12,4,11); field capsule min-height 35, radius 17.5;
  field left edge at 54 (attach 40pt circle + gaps); panel min height 44
- emoji button center ≈61pt from field right (68.5 with send); mic ↔ send swap is a spring scale-in
- pinned date pill appears under the nav (top = navBottom+6) when the date header scrolls off

## 6. Scroll physics (CoreListDemo/ScrollPhysics — 1:1 port, numerically verified)

Units: offset pt, velocity pt/ms, time ms.
- **RubberBand** (touch c=0.55; trackpad 0.715):
  `banded(d) = range·(1 − 1/(1 + c·d/range))`, range = viewport height.
  Verified: range 852, d=200 → 97.42; inverse exact.
- **Deceleration**: per-step decay `rate^dt`, rate **0.998/ms**; analytic integral for dx;
  velocity floor **0.01** pt/ms; settle tolerance **0.5** pt.
  At bound: fixed spring `0.99^dt` (ln = −0.0100503) toward the edge.
  Verified: v0=0.5 → stops ≈245pt in ≈2.0s (analytic ≈250); bound bounce overshoot ≈20pt, settles on edge.
- **Projection**: closed-form exponential integral to the velocity floor.
- **ReleaseDecision**:
  - decelerate iff |v| ≥ **0.25** pt/ms (0.0625²); fast flick ≥ **0.6** (0.36²)
  - recognizer velocity arrives in px/s → ×0.001; blend previous/latest **0.75/0.25**
  - streak: break if |v| < **0.13** pt/ms (0.0169²) or direction reverses; timeout **1.0 s**;
    growth after 3 streaks: `steps·min(dist/240, 0.9)`, multiplier cap **16**
- Phases: idle / dragging / decelerating. Offset 0 = bottom (newest) in spike coords;
  Android impl may invert, constants unchanged.

## 7. Curves & durations (ListViewAnimation.swift / Transition.swift)

- `system` spring ≈ bezier(0.23, 1, 0.32, 1) (spike values: 0.25→0.775, 0.5→0.966)
- `easeInOut` = bezier(0.42, 0, 0.58, 1); `easeIn` = bezier(0.42, 0, 1, 1)
- `slide` (ComponentTransition) = custom(0.33, 0.52, 0.25, 0.99)
- Durations observed/used: new-message list move 340ms `system`; bubble pop 340ms scale 0.86→1
  (origin bottom-tail corner); context menu 340ms scale from bubble point; swipe-return 320ms;
  reaction pill-in 340ms; reply bar 260ms; long-press threshold 430ms; swipe-arm 46pt.

## 8. Gestures

- drag: 1:1 finger tracking inside bounds, rubber-banded outside
- flick: ReleaseDecision above; repeated same-direction flicks accelerate (streak multiplier)
- long-press (430ms, cancels on >8px vertical move): context menu above/below bubble,
  highlighted fill swap, background blur + slight scale-down of content
- swipe-to-reply: horizontal, direction toward screen center side (incoming → right),
  damped 0.72×, arms at 46pt with haptic, spring return; cancels scroll
- tap reaction pill toggles own reaction (count ±1, active tint)

## 9. Substrate notes for Android (from spike evidence)

- Bubble path is pure vector math → draw at final size on Canvas; do **not** use 9-patch
  (resampling softens the 0.583pt outline) and do not use CSS-style radius clipping.
- Scroll physics must be a custom state machine; stock fling (OverScroller / LazyColumn)
  cannot reproduce UIScrollView decay+bounce+streak behavior. Time-based (per-ms) integration
  is refresh-rate independent (60/90/120Hz identical).
- Text: last-line trailing timestamp needs explicit measurement (StaticLayout line rects /
  TextLayoutResult); plan for edge-case line-break differences vs CoreText.
- All rendering above is toolkit-agnostic: custom `View.onDraw`+Canvas, Compose Canvas, or Skia
  reproduce the same paths; differences are sub-pixel rasterization only.
