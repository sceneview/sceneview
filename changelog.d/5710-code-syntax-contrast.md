<!-- category: Fixed -->
- **Website syntax contrast.** Light-theme use-case comments now reach 4.63:1, and the supplemental syntax palette has light variants above 4.6:1. CSS-based regression checks cover the site's syntax classes and all Material documentation token colors in both themes; existing documentation corrections and dark colors are preserved.

<!--
Contrast audit (CSS source, ordinary code surface; ratios rounded only for reporting).
The reported keyword/function failures were already corrected in #5683; no docs CSS changes needed.
Material defaults are snapshotted from deployed 9.8.2 CSS; a dependency-version guard requires refresh.

Theme | Token selectors/roles | Color | Background | Opacity | Ratio
light | .tok-keyword, .tok-function, .syn-key, .syn-pink, .syn-purple, .syn-tag, .code-keyword | #1346D1 | #F1F3F5 | 1 | 6.68:1
light | .tok-string, .syn-str, .syn-string, .syn-green, .syn-green-light, .code-string | #166534 | #F1F3F5 | 1 | 6.41:1
light | .tok-number, .syn-num, .syn-orange, .code-number | #805400 | #F1F3F5 | 1 | 5.93:1
light | .tok-type, .syn-fn, .syn-blue, .syn-blue-light, .code-function, .web-hero__code .syn-comment, .web-hero__code .syn-string, .web-hero__code .syn-fn, .web-hero__code .syn-tag, --md-code-hl-name-color | #1A1A2E | #F1F3F5 | 1 | 15.33:1
light | .syn-com, .syn-comment, .code-comment, --md-code-hl-operator-color, --md-code-hl-punctuation-color, --md-code-hl-comment-color, --md-code-hl-generic-color, --md-code-hl-variable-color | #3D4654 | #F1F3F5 | 1 | 8.57:1
light | .tok-fn | #0767DE | #F1F3F5 | 1 | 4.72:1
light | .tok-kw | #0673A4 | #F1F3F5 | 1 | 4.72:1
light | .tok-prop | #942EFA | #F1F3F5 | 1 | 4.68:1
light | .tok-ident | #0469D9 | #F1F3F5 | 1 | 4.69:1
light | .hero-relight-code .f | #60A5FA | #050812 | 1 | 7.87:1
light | .hero-relight-code .s | #7DD3FC | #050812 | 1 | 12.00:1
light | .hero-relight-code .k | #C084FC | #050812 | 1 | 7.57:1
light | .hero-relight-code .c | #6EE7B7 | #050812 | 1 | 13.12:1
light | use-case comments | #1A1A2E | #F1F3F5 | 0.62 | 4.63:1
light | --md-code-hl-number-color, --md-code-hl-special-color | #d61355 | #F1F3F5 | 1 | 4.62:1
light | --md-code-hl-function-color | #a444b5 | #F1F3F5 | 1 | 4.64:1
light | --md-code-hl-constant-color | #6e59d9 | #F1F3F5 | 1 | 4.61:1
light | --md-code-hl-keyword-color | #3d6bc2 | #F1F3F5 | 1 | 4.63:1
light | --md-code-hl-string-color | #1c7d4d | #F1F3F5 | 1 | 4.62:1
dark | .tok-keyword, .tok-function, .syn-key, .syn-pink, .syn-purple, .syn-tag, .code-keyword | #7D9BFF | #1B212D | 1 | 6.15:1
dark | .tok-string, .syn-str, .syn-string, .syn-green, .syn-green-light, .code-string | #56D364 | #1B212D | 1 | 8.37:1
dark | .tok-number, .syn-num, .syn-orange, .code-number | #F59E0B | #1B212D | 1 | 7.51:1
dark | .tok-type, .syn-fn, .syn-blue, .syn-blue-light, .code-function, .web-hero__code .syn-comment, .web-hero__code .syn-string, .web-hero__code .syn-fn, .web-hero__code .syn-tag, --md-code-hl-name-color | #F3F4F6 | #1B212D | 1 | 14.66:1
dark | .syn-com, .syn-comment, .code-comment, --md-code-hl-operator-color, --md-code-hl-punctuation-color, --md-code-hl-comment-color, --md-code-hl-generic-color, --md-code-hl-variable-color | #A4ABB7 | #1B212D | 1 | 6.98:1
dark | .tok-fn | #60A5FA | #1B212D | 1 | 6.34:1
dark | .tok-kw | #38BDF8 | #1B212D | 1 | 7.53:1
dark | .tok-prop | #C084FC | #1B212D | 1 | 6.10:1
dark | .tok-ident | #93C5FD | #1B212D | 1 | 8.94:1
dark | .hero-relight-code .f | #60A5FA | #050812 | 1 | 7.87:1
dark | .hero-relight-code .s | #7DD3FC | #050812 | 1 | 12.00:1
dark | .hero-relight-code .k | #C084FC | #050812 | 1 | 7.57:1
dark | .hero-relight-code .c | #6EE7B7 | #050812 | 1 | 13.12:1
dark | use-case comments | #F3F4F6 | #1B212D | 0.6 | 6.12:1
dark | --md-code-hl-number-color | #e6695b | #1B212D | 1 | 5.02:1
dark | --md-code-hl-special-color | #f06090 | #1B212D | 1 | 5.21:1
dark | --md-code-hl-function-color | #c973d9 | #1B212D | 1 | 5.33:1
dark | --md-code-hl-constant-color | #9383e2 | #1B212D | 1 | 5.06:1
dark | --md-code-hl-keyword-color | #6791e0 | #1B212D | 1 | 5.15:1
dark | --md-code-hl-string-color | #2fb170 | #1B212D | 1 | 5.87:1

Changed light tokens (old -> new):
.tok-fn: #60A5FA -> #0767DE, 2.29 -> 4.72:1
.tok-kw: #38BDF8 -> #0673A4, 1.93 -> 4.72:1
.tok-prop: #C084FC -> #942EFA, 2.38 -> 4.68:1
.tok-ident: #93C5FD -> #0469D9, 1.62 -> 4.69:1
.uc-syn-comment: #1A1A2E at 0.60 -> 0.62 opacity, 4.35 -> 4.63:1
Supplemental tok-fn/kw/prop/ident classes currently have no HTML consumers.
All dark values are unchanged. Existing Material light keyword #3D6BC2 is 4.63:1; function #A444B5 is 4.64:1.
No visual browser captures, deployed-change verification, or GPU/device checks were performed.
-->
