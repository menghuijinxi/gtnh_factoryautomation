"use strict";
// Counts are integers throughout; shared intermediates are combined before rounding batches.
((root, factory) => {
  const core = factory();
  if (typeof module === 'object' && module.exports) module.exports = core;
  else root.webRecipePlannerCore = core;
})(typeof window === 'object' ? window : globalThis, () => {
  const quantity = item => BigInt(item.amount ?? item.count ?? 1);
  const same = (a, b) => a.key === b.key;
  const outputs = recipe => [...(recipe.outputs || []), ...(recipe.fluidOutputs || [])];
  function yieldFor(recipe, item) {
    const matches = outputs(recipe).filter(out => same(out, item));
    if (!matches.length) throw new Error('此配方不产出所选材料，请重新选择。');
    if (matches.some(out => out.chance != null && out.chance < 10000))
      throw new Error('概率产物不能保证目标数量，请选择确定产出的配方。');
    const amount = matches.reduce((sum, out) => sum + quantity(out), 0n);
    if (amount <= 0n) throw new Error('配方没有有效的目标产出数量。');
    return amount;
  }
  function ingredients(route) {
    const items = (route.recipe.inputs || []).flatMap((slot, index) => {
      if (!slot.choices?.length) return [];
      const item = slot.choices[route.choices?.[index] ?? 0];
      if (!item) throw new Error('替代材料已失效，请重新选择配方。');
      return [{item, amount: quantity(item), consumed: item.consumed !== false && quantity(item) !== 0n}];
    });
    return [...items, ...(route.recipe.fluidInputs || []).map(item => ({item, amount: quantity(item), consumed: true}))];
  }
  function calculate(target, count, routes) {
    if (!/^[1-9][0-9]{0,29}$/.test(String(count))) throw new Error('目标数量须为 1 到 30 位的正整数。');
    if (!target) return {steps: [], raw: [], tools: [], surplus: [], byproducts: []};
    const nodes = new Map(), visiting = new Set(), visited = new Set(), order = [];
    function visit(item, depth) {
      if (visiting.has(item.key)) throw new Error('这项配方会形成循环，请把循环中的材料设为原料，或选择其他配方。');
      if (visited.has(item.key)) return;
      if (depth > 48 || nodes.size >= 256) throw new Error('线路超过 48 层或 256 种材料，请将部分中间材料设为原料。');
      visiting.add(item.key);
      const route = routes.get(item.key), inputs = route ? ingredients(route) : [];
      if (route) yieldFor(route.recipe, item);
      nodes.set(item.key, {item, route, inputs, required: 0n});
      for (const input of inputs) if (input.consumed && input.amount > 0n) visit(input.item, depth + 1);
      visiting.delete(item.key); visited.add(item.key); order.push(item.key);
    }
    visit(target, 0);
    nodes.get(target.key).required = BigInt(count);
    const steps = [], raw = [], tools = new Map(), surplus = [], byproducts = new Map();
    for (const key of order.reverse()) {
      const node = nodes.get(key), {item, route, required, inputs} = node;
      if (!route) {raw.push({item, amount: required}); steps.push(node); continue;}
      const output = yieldFor(route.recipe, item), batches = (required + output - 1n) / output;
      node.batches = batches; node.produced = batches * output;
      if (node.produced > required) surplus.push({item, amount: node.produced - required});
      const localTools = new Map();
      for (const input of inputs) {
        if (input.amount < 0n) throw new Error('配方材料数量无效，请选择其他配方。');
        if (input.consumed && input.amount > 0n) nodes.get(input.item.key).required += batches * input.amount;
        else if (input.consumed) continue;
        else {
          const amount = input.amount > 0n ? input.amount : 1n, previous = localTools.get(input.item.key);
          localTools.set(input.item.key, {item: input.item, amount: (previous?.amount || 0n) + amount});
        }
      }
      for (const [toolKey, tool] of localTools) if (!tools.has(toolKey) || tools.get(toolKey).amount < tool.amount) tools.set(toolKey, tool);
      for (const product of outputs(route.recipe)) {
        if (same(product, item) || quantity(product) <= 0n) continue;
        const productKey = product.key + ':' + (product.chance ?? 10000), previous = byproducts.get(productKey);
        byproducts.set(productKey, {item: product, amount: (previous?.amount || 0n) + batches * quantity(product), chance: product.chance ?? 10000});
      }
      steps.push(node);
    }
    return {steps, raw, tools: [...tools.values()], surplus, byproducts: [...byproducts.values()]};
  }
  return {calculate, ingredients, yieldFor, outputs, quantity};
});
