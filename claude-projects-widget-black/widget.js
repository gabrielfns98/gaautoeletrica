// Projetos do Claude Code: 4 teclas, cada uma abre o projeto no Claude.
const FULL = { maxWidth: "infinity", maxHeight: "infinity" };
const system = ({ ground = { light: "#FFFFFF", dark: "#1F1F1F" }, well = { light: "#F4F4F4", dark: "#2C2C2C" }, ink = { light: "#1A1A1A", dark: "#EFEFEF" }, gray = { light: "#1A1A1AB3", dark: "#EFEFEFB3" }, accent = ink, muted = { light: "#1A1A1A9E", dark: "#EFEFEF8C" } } = {}) => {
  const t = (s, font, weight, o = {}) => Text(String(s), { font, weight, color: ink, lineLimit: 1, ...o });
  return { ground, well, ink, gray, accent, muted, t, second: (s, font = 15, o = {}) => t(s, font, "regular", { color: gray, ...o }),
    root: { containerBackground: { linear: [ground, ground] }, tint: accent, color: ink, lineGap: 3, padding: 4, ...FULL } }; };
// Black, with Claude's own orange as the accent.
const { well, ink, accent, t, second, root } = system({ ground: { light: "#000000", dark: "#000000" }, well: { light: "#1F1F1F", dark: "#1C1C1C" }, ink: { light: "#FFFFFF", dark: "#FFFFFF" }, gray: { light: "#FFFFFFB3", dark: "#FFFFFFB3" }, accent: { light: "#D97757", dark: "#D97757" }, muted: { light: "#FFFFFFB0", dark: "#FFFFFF91" } });

const P = "https://claude.ai/code/project/";
const PROJECTS = [
  { short: "ONE", name: "ONE", icon: "number-circle-one", url: P + "chan_0115ASgmCrbT7S9ykkA9KzhC" },
  { short: "AmyOs", name: "AmyOs", icon: "cpu", url: P + "chan_01PAFw2FhzrHzDKEASNkstrh" },
  { short: "BYU", name: "BYU - Grading", icon: "graduation-cap", url: P + "chan_01NmZmVcnTaf5E7cTo6BD9rF" },
  { short: "Agentes", name: "Agentes de Prospecção", icon: "target", url: P + "chan_013U75ex6NL1nvdcDWeAvU3n" },
];
const SHORTCUTS = [
  { name: "Claude Code", line: "Todas as sessões", icon: "terminal-window", url: "https://claude.ai/code" },
  { name: "Nova conversa", line: "Um chat em branco", icon: "chat", url: "https://claude.ai/new" },
  { name: "Projetos do chat", line: "Seus projetos no claude.ai", icon: "folder", url: "https://claude.ai/projects" },
];
const LEFT = { textAlign: "leading", maxWidth: "infinity", frameAlign: "leading" };

// The motif: a key. A dark well with the project's icon, the accent inside it.
const key = (icon, d, font) => Icon(icon, { font, style: "duotone", color: ink, fill: accent, width: d, height: d, background: well, cornerRadius: Math.round(d * 0.3) });

widget = {
  layout: 2,
  initialState: {},
  render(ctx) {
    const f = ctx.family, W = ctx.width, H = ctx.height, base = { ...root, align: "leading" };
    // small: a quiet title, then 2 x 2 keys with the short names under them.
    if (f === "small") {
      const cell = p => Link(p.url, VStack({ align: "leading", spacing: 4, height: 48, ...LEFT }, key(p.icon, 28, 17), t(p.short, 13, "semibold")));
      return VStack({ ...base, spacing: 0 }, second("Projetos", 13, { height: 16 }), Spacer({ minLength: 4 }),
        HStack({ spacing: 8 }, cell(PROJECTS[0]), cell(PROJECTS[1])), Spacer({ minLength: 6 }), HStack({ spacing: 8 }, cell(PROJECTS[2]), cell(PROJECTS[3])));
    }
    // medium: a quiet title, then the 4 keys in a row, large, the short names under them.
    if (f === "medium") {
      const cell = p => Link(p.url, VStack({ align: "leading", spacing: 6, ...LEFT }, key(p.icon, 56, 28), t(p.short, 15, "semibold")));
      return VStack({ ...base, spacing: 8 }, second("Meus projetos", 15, { height: 20 }), Spacer({ minLength: 0 }), HStack({ spacing: 8 }, PROJECTS.map(cell)));
    }
    // large and extraLarge: a title, then 2 x 2 big keys with the whole name under each.
    const gridH = 278;
    const cell = p => Link(p.url, VStack({ align: "leading", spacing: 12, maxWidth: "infinity", height: (gridH - 16) / 2, frameAlign: "topLeading" }, key(p.icon, 56, 28), t(p.name, 17, "semibold", { lineLimit: 2, ...LEFT })));
    const grid = VStack({ spacing: 16, height: gridH }, HStack({ spacing: 8 }, cell(PROJECTS[0]), cell(PROJECTS[1])), HStack({ spacing: 8 }, cell(PROJECTS[2]), cell(PROJECTS[3])));
    const head = second("Meus projetos", 15, { height: 32, ...LEFT });
    if (f === "large") return VStack({ ...base, spacing: 8 }, head, grid);
    // extraLarge adds a block of a new kind: shortcuts into Claude.
    const row = s => Link(s.url, HStack({ spacing: 12, height: 48, maxWidth: "infinity" }, key(s.icon, 36, 20), VStack({ align: "leading", spacing: 6, maxWidth: "infinity" }, t(s.name, 15, "semibold", LEFT), second(s.line, 15, LEFT))));
    return VStack({ ...base, spacing: 8 }, head, grid, second("Atalhos", 15, { height: 20 }), VStack({ spacing: 8 }, SHORTCUTS.map(row)));
  },
};
