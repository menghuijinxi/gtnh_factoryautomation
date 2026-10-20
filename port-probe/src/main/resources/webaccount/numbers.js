"use strict";
// Decimal strings and BigInt keep Long-sized quantities exact, including their hover values.
window.webNumbers = (() => {
  const units = [
    {base: 10000n, name: "万"},
    {base: 100000000n, name: "亿"},
    {base: 1000000000000n, name: "万亿"},
    {base: 10000000000000000n, name: "亿亿"}
  ];
  function parse(value) {
    const raw = String(value ?? 0).trim();
    const match = /^([+-]?)(\d+)(?:\.(\d+))?$/.exec(raw);
    if (!match) return {raw};
    const whole = match[2].replace(/^0+(?=\d)/, ""), fraction = match[3] || "";
    const negative = match[1] === "-" && /[1-9]/.test(whole + fraction);
    return {raw, whole, fraction, sign: negative ? "-" : ""};
  }
  function full(value) {
    const parsed = parse(value);
    if (parsed.whole === undefined) return parsed.raw;
    return parsed.sign + parsed.whole.replace(/\B(?=(\d{4})+(?!\d))/g, ",")
      + (parsed.fraction ? "." + parsed.fraction : "");
  }
  function quantity(value) {
    const parsed = parse(value);
    if (parsed.whole === undefined || BigInt(parsed.whole) < units[0].base) return full(value);
    const scale = 10n ** BigInt(parsed.fraction.length);
    const absolute = BigInt(parsed.whole) * scale + BigInt(parsed.fraction || "0");
    let index = units.length - 1;
    while (absolute < units[index].base * scale) index--;
    const rounded = i => (absolute * 10n + units[i].base * scale / 2n) / (units[i].base * scale);
    let tenths = rounded(index);
    // Rounding at a unit boundary should become 1.0亿, rather than 10000.0万.
    if (tenths >= 100000n && index < units.length - 1) tenths = rounded(++index);
    return parsed.sign + full(tenths / 10n) + "." + tenths % 10n + units[index].name;
  }
  function chinese(value) {
    const parsed = parse(value);
    if (parsed.whole === undefined || parsed.fraction || parsed.whole.length > 20) return full(value);
    let remaining = BigInt(parsed.whole), index = 0;
    const parts = [], labels = ["", "万", "亿", "万亿", "亿亿"];
    while (remaining) {
      const group = remaining % 10000n;
      if (group) parts.unshift(String(group) + labels[index]);
      remaining /= 10000n;index++;
    }
    return parsed.sign + (parts.join(" ") || "0");
  }
  return {full, quantity, chinese};
})();
