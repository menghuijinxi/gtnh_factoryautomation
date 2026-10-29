"use strict";
window.webRecipePlanner = (() => {
  const core = window.webRecipePlannerCore;
  let target = null, amount = '1', routes = new Map(), selected = null, picker = 'target', query = '', pickerPage = 0;
  let context, visible = [], revision = 0, exportText = '';
  const reset = () => {target = null; amount = '1'; routes.clear(); selected = null; picker = 'target'; query = ''; pickerPage = 0; visible = []; revision++;};
  function start(item, recipe) {
    if (recipe) core.yieldFor(recipe, item);
    reset(); target = item; selected = item; picker = 'recipe';
    if (recipe) routes.set(item.key, {recipe, choices: {}});
  }
  const valid = (ctx, stamp) => context === ctx && ctx.current() && revision === stamp;
  const unit = item => item.fluid ? ' mB' : '';
  function summaryTable(title, rows, kind, ctx) {
    const {esc, icon, presentationName: name, number} = ctx;
    return `<section class="panel route-summary"><h2>${title}<small>${rows.length} 种</small></h2>${rows.length ? `<div class="table-scroll"><table><thead><tr><th>材料</th><th>${kind === 'tools' ? '需备数量' : '数量'}</th></tr></thead><tbody>${rows.map(row => `<tr data-route-summary="${kind}" data-key="${esc(row.item.key)}"><td><span class="route-resource">${icon(row.item)}${name(row.item)}${row.chance < 10000 ? `<small>概率 ${esc(row.chance / 100)}% · 最大产出</small>` : ''}</span></td><td>${number(row.amount.toString())}${unit(row.item)}</td></tr>`).join('')}</tbody></table></div>` : '<p class="muted small">暂无</p>'}</section>`;
  }
  function stepCard(step, ctx) {
    const {esc, icon, presentationName: name, number} = ctx, {item, route, required, batches} = step;
    const fields = route ? (route.recipe.inputs || []).map((slot, index) => {
      if (!slot.choices?.length) return '';
      const choice = slot.choices[route.choices[index] ?? 0];
      return `<label class="route-ingredient">${icon(choice)}<span>输入 ${index + 1}${choice.consumed === false || core.quantity(choice) === 0n ? ' · 不消耗' : ''}</span>${slot.choices.length > 1 ? `<select data-route-choice="${esc(item.key)}" data-slot="${index}" aria-label="${esc(item.name)}的输入 ${index + 1}">${slot.choices.map((option, i) => `<option value="${i}" ${i === (route.choices[index] ?? 0) ? 'selected' : ''}>${esc(option.name)} × ${esc(core.quantity(option) || 1n)}</option>`).join('')}</select>` : `<span>${name(choice)} × ${number((core.quantity(choice) || 1n).toString())}</span>`}</label>`;
    }).join('') : '';
    return `<article class="panel route-step ${selected?.key === item.key ? 'active' : ''}" data-route-step="${esc(item.key)}"><header><div class="route-resource">${icon(item)}<div><strong>${name(item)}</strong><small>需求 ${number(required.toString())}${unit(item)}</small></div></div><button data-route-action="choose" data-key="${esc(item.key)}">${route ? '更换配方' : '选择配方'}</button></header>${route ? `<div class="route-step-info"><strong>${esc(route.recipe.machine)}</strong><span>合成 ${number(batches.toString())} 轮 · 产出 ${number(step.produced.toString())}${unit(item)}</span><button class="text-link" data-route-action="raw" data-key="${esc(item.key)}">设为原料</button></div>${fields ? `<details><summary>输入材料与矿辞选择</summary>${fields}</details>` : ''}${route.recipe.fluidInputs?.length ? `<p class="small muted">流体输入：${route.recipe.fluidInputs.map(fluid => `${name(fluid)} ${number(core.quantity(fluid).toString())} mB / 轮`).join('、')}</p>` : ''}` : '<p class="muted small">作为原料计入总用量；选择配方可继续展开上游。</p>'}</article>`;
  }
  function recipeOption(recipe, index, ctx) {
    const {esc, icon, presentationName: name, number} = ctx;
    let reason = '', output;
    try {output = core.yieldFor(recipe, selected);} catch (error) {reason = error.message;}
    const ingredients = core.ingredients({recipe, choices: {}});
    return `<article class="route-recipe"><h3>${esc(recipe.machine)}</h3><div class="route-recipe-inputs">${ingredients.map(input => `<span class="route-resource">${icon(input.item)}<span>${name(input.item)} × ${number((input.amount || 1n).toString())}${unit(input.item)}${!input.consumed ? '（不消耗）' : ''}</span></span>`).join('') || '<span class="muted">无消耗输入</span>'}</div><p class="small">${output ? `每轮产出 ${number(output.toString())}${unit(selected)}` : esc(reason)}${recipe.durationTicks ? ` · ${number(recipe.durationTicks / 20)} 秒 · ${number(recipe.eut)} EU/t` : ''}</p><button class="primary" data-route-action="use" data-index="${index}" ${reason ? 'disabled' : ''}>选用此配方</button></article>`;
  }
  async function render(ctx) {
    context = ctx;
    const stamp = ++revision, {esc, icon, presentationName: name, number} = ctx;
    const result = core.calculate(target, amount, routes);
    ctx.remember(result.steps.map(step => step.item));
    const pickingTarget = picker === 'target';
    const parameters = pickingTarget ? {q: query, type: 'all', page: pickerPage, limit: 24} : {item: selected.fluid ? selected.presentationKey || selected.key : selected.key, q: query, page: pickerPage, mode: 'recipes'};
    const data = await ctx.api(pickingTarget ? 'catalog/items' : 'catalog/recipes', parameters);
    if (!valid(ctx, stamp)) return;
    const size = pickingTarget ? 24 : 12;
    const last = Math.max(0, Math.ceil(data.total / size) - 1);
    if (pickerPage > last) {pickerPage = last; return ctx.render();}
    visible = pickingTarget ? data.items : data.recipes;
    if (pickingTarget) ctx.remember(visible);
    const pagination = window.webPagination.render({key: 'route-picker', total: data.total, size, page: pickerPage, summary: `共 ${number(data.total)} 项${data.indexing ? ' · 索引中' : ''}`, current: () => valid(ctx, stamp), change: async value => {revision++; pickerPage = value; await ctx.render();}});
    const pickerBody = pickingTarget ? `<div class="route-targets">${visible.map((item, index) => `<button class="route-target" data-route-action="target" data-index="${index}">${icon(item)}<span>${name(item)}<small>${esc(item.registry)}</small></span></button>`).join('')}</div>` : visible.map((recipe, index) => recipeOption(recipe, index, ctx)).join('');
    const steps = result.steps.map(step => stepCard(step, ctx)).join('');
    exportText = target ? [`目标：${target.name} × ${amount}${unit(target)}`, '', '合成线路', ...result.steps.map(step => `${step.item.name}：需求 ${step.required}${unit(step.item)}；${step.route ? `${step.route.recipe.machine} × ${step.batches} 轮` : '原料'}`), ...[['消耗原料', result.raw], ['不消耗工具（顺序复用）', result.tools], ['整批余量', result.surplus], ['副产物（不抵扣需求）', result.byproducts]].flatMap(([title, rows]) => ['', title, ...rows.map(row => `${row.item.name} [${row.item.registry}${row.item.meta == null ? '' : ':' + row.item.meta}${row.item.tagged ? ' · NBT ' + (row.item.variant || row.item.key) : ''}] × ${row.amount}${unit(row.item)}${row.chance < 10000 ? '（概率 ' + row.chance / 100 + '%，最大产出）' : ''}`)])].join('\n') : '';
    ctx.replace(`<div class="page-heading"><div><h1>合成线路</h1><p>从全部配方逐级选择，汇总原料使用量</p></div><button data-do="refresh">↻ 刷新</button></div><section class="panel route-goal"><div class="route-resource">${target ? icon(target) + `<div><strong>${name(target)}</strong><small>${esc(target.registry)}</small></div>` : '<strong>先选择目标物品或流体</strong>'}</div><button data-route-action="pick-target">${target ? '更换目标' : '选择目标'}</button>${target ? `<form id="route-amount-form"><label for="route-amount">目标数量${unit(target)}</label><input id="route-amount" type="text" inputmode="numeric" pattern="[0-9]+" maxlength="30" value="${esc(amount)}" required><button class="primary" type="submit">更新用量</button></form><button data-route-action="export">导出清单</button>` : ''}</section><div class="route-layout"><main class="route-main">${target ? `<div class="route-totals"><strong>${result.steps.filter(step => step.route).length} 个合成步骤</strong><span>${result.raw.length} 种消耗原料</span><span>${result.tools.length} 种不消耗工具</span></div><div class="notice info">用量按目标数量和整批轮数计算，相同中间材料先合并再取整。不扣除 ME 库存；副产物和退回容器不抵扣需求，不消耗工具按顺序复用统计。</div><h2>线路步骤</h2><div class="route-steps">${steps}</div>${summaryTable('消耗原料总量', result.raw, 'raw', ctx)}${result.tools.length ? summaryTable('不消耗工具', result.tools, 'tools', ctx) : ''}${result.surplus.length ? summaryTable('整批余量', result.surplus, 'surplus', ctx) : ''}${result.byproducts.length ? summaryTable('副产物', result.byproducts, 'byproducts', ctx) : ''}` : '<div class="panel empty">选择目标后，为需要自制的材料选择配方；其余材料计入原料总量。<br>也可从“配方查询”点击“以此规划线路”开始。</div>'}</main><aside class="panel route-picker" id="route-picker"><h2>${pickingTarget ? '选择目标' : '为 ' + name(selected) + ' 选择配方'}</h2><form id="route-search-form"><label for="route-search">${pickingTarget ? '搜索物品或流体' : '搜索机器'}</label><div class="route-search"><input id="route-search" value="${esc(query)}" maxlength="200" placeholder="支持中文、拼音、注册名"><button type="submit">搜索</button></div></form>${pagination}${pickerBody || `<p class="muted">${data.indexing ? '配方仍在索引，请稍后刷新。' : '暂无匹配项。可修改搜索，或将此材料保留为原料。'}</p>`}</aside></div>`);
  }
  async function click(button) {
    const ctx = context;
    if (!ctx?.current()) return;
    switch (button.dataset.routeAction) {
      case 'pick-target': picker = 'target'; query = ''; pickerPage = 0; break;
      case 'target': {
        const item = visible[Number(button.dataset.index)];
        if (target && target.key !== item.key && !confirm('更换目标会清空当前线路，继续？')) return;
        if (!target || target.key !== item.key) {routes.clear(); amount = '1';}
        target = item; selected = item; picker = 'recipe'; query = ''; pickerPage = 0; break;
      }
      case 'choose': selected = core.calculate(target, amount, routes).steps.find(step => step.item.key === button.dataset.key).item; picker = 'recipe'; query = ''; pickerPage = 0; break;
      case 'raw': routes.delete(button.dataset.key); selected = target; picker = 'recipe'; query = ''; pickerPage = 0; break;
      case 'use': {
        const previous = routes.get(selected.key);
        routes.set(selected.key, {recipe: visible[Number(button.dataset.index)], choices: {}});
        try {core.calculate(target, amount, routes);} catch (error) {if (previous) routes.set(selected.key, previous); else routes.delete(selected.key); throw error;}
        break;
      }
      case 'export': {
        const blob = new Blob([exportText], {type: 'text/plain;charset=utf-8'}), url = URL.createObjectURL(blob), link = document.createElement('a');
        link.href = url; link.download = '合成线路-原料清单.txt'; link.click(); setTimeout(() => URL.revokeObjectURL(url), 1000); return;
      }
    }
    revision++;
    await ctx.render();
    if (['choose', 'pick-target'].includes(button.dataset.routeAction)) document.getElementById('route-picker')?.scrollIntoView({block: 'nearest'});
  }
  document.addEventListener('click', event => {
    const button = event.target.closest('[data-route-action]');
    if (button && !button.disabled) click(button).catch(error => context?.reportError(error));
  });
  document.addEventListener('submit', event => {
    if (!['route-search-form', 'route-amount-form'].includes(event.target.id)) return;
    event.preventDefault();
    if (!context?.current()) return;
    try {
      if (event.target.id === 'route-search-form') {query = document.getElementById('route-search').value.trim(); pickerPage = 0;}
      else {const value = document.getElementById('route-amount').value.trim(); core.calculate(target, value, routes); amount = value;}
      revision++;
      context.render();
    } catch (error) {context.reportError(error);}
  });
  document.addEventListener('change', event => {
    const key = event.target.dataset.routeChoice;
    if (!key || !context?.current()) return;
    const route = routes.get(key), index = event.target.dataset.slot, previous = route.choices[index];
    route.choices[index] = Number(event.target.value);
    try {core.calculate(target, amount, routes);} catch (error) {route.choices[index] = previous; event.target.value = previous ?? 0; context.reportError(error); return;}
    revision++;
    context.render();
  });
  return {reset, start, render};
})();
