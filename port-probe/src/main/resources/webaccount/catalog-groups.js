"use strict";
window.webCatalogGroups = (() => {
  const scopes=new Map();
  // Chevron and arrow paths from Lucide (ISC).
  const paths={chevron:'m9 18 6-6-6-6',previous:'m12 19-7-7 7-7 M5 12h14',next:'m12 5 7 7-7 7 M5 12h14'};
  const glyph=name=>`<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${paths[name]}"/></svg>`;
  async function render(scope,data,ctx) {
    let state=scopes.get(scope);
    if(!state || state.query!==ctx.q){state={query:ctx.q,open:new Map()};scopes.set(scope,state);}
    state.ctx=ctx;
    const {esc}=ctx,html=[];
    for(const row of data.items || []) {
      if(!row.grouped){html.push(ctx.item(row));continue;}
      const group=row.catalogGroup,expanded=state.open.has(group.id),memberPage=state.open.get(group.id) || 0;
      const attrs=`data-catalog-scope="${esc(scope)}" data-catalog-group="${esc(group.id)}"`;
      let members='';
      if(expanded) {
        try {
          let result=await ctx.api('catalog/items',{...ctx.filters,q:ctx.q,type:'all',group:group.id,page:memberPage,limit:ctx.limit});
          if(!ctx.current())return '';
          const last=Math.max(0,Math.ceil(result.total/ctx.limit)-1);
          if(memberPage>last){state.open.set(group.id,last);result=await ctx.api('catalog/items',{...ctx.filters,q:ctx.q,type:'all',group:group.id,page:last,limit:ctx.limit});}
          if(!ctx.current())return '';
          ctx.remember?.(result.items);
          const current=state.open.get(group.id) || 0;
          members=`<div class="catalog-group-members ${ctx.grid?'inventory':''}">${result.items.map(ctx.item).join('') || '<p class="muted small">暂无匹配成员</p>'}</div><div class="catalog-group-pagination"><button ${attrs} data-catalog-page="${current-1}" ${current?'':'disabled'} aria-label="组内上一页" title="组内上一页">${glyph('previous')}</button><span>${current+1} / ${Math.max(1,Math.ceil(result.total/ctx.limit))}</span><button ${attrs} data-catalog-page="${current+1}" ${(current+1)*ctx.limit>=result.total?'disabled':''} aria-label="组内下一页" title="组内下一页">${glyph('next')}</button></div>`;
        } catch(error) {
          if(error.name==='AbortError')throw error;
          members=`<p class="catalog-group-error" role="status">${esc(error.message)}</p><button ${attrs} data-catalog-retry title="重新读取">重新读取</button>`;
        }
      }
      html.push(`<section class="catalog-group ${expanded?'expanded':''}" data-node-key="catalog:${esc(scope)}:${esc(group.id)}"><button class="catalog-group-heading" ${attrs} aria-expanded="${expanded}" title="${esc(group.name || row.name)}">${glyph('chevron')}${ctx.icon(row)}<span class="catalog-group-title"><strong>${esc(group.name || row.name)}</strong><small>${group.count} 种</small></span></button>${members}</section>`);
    }
    return html.join('');
  }
  document.addEventListener('click',async event=>{
    const button=event.target.closest('[data-catalog-group]');
    if(!button || button.disabled)return;
    const state=scopes.get(button.dataset.catalogScope);
    if(!state?.ctx.current())return;
    const id=button.dataset.catalogGroup;
    if(button.hasAttribute('data-catalog-page'))state.open.set(id,Math.max(0,Number(button.dataset.catalogPage)));
    else if(!button.hasAttribute('data-catalog-retry')){
      if(state.open.has(id))state.open.delete(id);else state.open.set(id,0);
    }
    await state.ctx.refresh();
  });
  window.addEventListener('web-session',()=>scopes.clear());
  return {render};
})();
