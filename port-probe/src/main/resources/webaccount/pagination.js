"use strict";
window.webPagination = (() => {
  const views=new Map();
  const esc=value=>String(value).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const pages=(total,size)=>Math.max(1,Math.ceil(Math.max(0,Number(total)||0)/size));
  const clamp=(page,count)=>Math.max(0,Math.min(count-1,Math.floor(Number(page)||0)));
  function render(options) {
    const {key,total,size=1,summary='',className='',previousAttrs='',nextAttrs='',compact=false,suffix=''}=options;
    const count=pages(total,size),page=clamp(options.page,count),disabled=count<=1?'disabled':'';
    views.set(key,{...options,page,count});
    const id='pagination-'+key+suffix;
    return `<div class="pagination ${className}" data-pagination="${esc(key)}" role="group" aria-label="${esc(options.label || '分页')}">${summary?`<span class="pagination-summary">${summary}</span>`:''}<div class="pagination-controls"><button data-pagination-action="previous" ${previousAttrs} ${disabled} aria-label="${esc(options.previousLabel || '上一页')}" title="${page===0?'上一页：循环到末页':'上一页'}">${compact?'←':'上一页'}</button><span class="pagination-position" aria-live="polite">第 ${page+1} / ${count} 页</span><button data-pagination-action="next" ${nextAttrs} ${disabled} aria-label="${esc(options.nextLabel || '下一页')}" title="${page===count-1?'下一页：循环到首页':'下一页'}">${compact?'→':'下一页'}</button><label class="pagination-jump" for="${esc(id)}">跳至 <input id="${esc(id)}" type="text" inputmode="numeric" pattern="[0-9]+" maxlength="12" value="${page+1}" aria-label="跳转页码" ${disabled}> 页</label><button data-pagination-action="jump" ${disabled}>跳转</button></div></div>`;
  }
  async function change(control,action) {
    const root=control.closest('[data-pagination]'),view=views.get(root?.dataset.pagination);
    if(!view || view.current && !view.current())return;
    let target;
    const input=root.querySelector('.pagination-jump input');
    if(action==='jump') {
      const value=input.value.trim();
      if(!/^[0-9]+$/.test(value)){input.setCustomValidity('请输入整数页码');input.reportValidity();return;}
      target=clamp(Number(value)-1,view.count);input.value=String(target+1);
    } else target=(view.page+(action==='next'?1:-1)+view.count)%view.count;
    input.setCustomValidity('');
    if(target===view.page)return;
    try {await view.change(target);}
    catch(error){if(error.name!=='AbortError'){const toast=document.getElementById('toast');if(toast){toast.textContent=error.message;toast.hidden=false;}}}
  }
  document.addEventListener('click',event=>{
    const button=event.target.closest('[data-pagination-action]');
    if(button && !button.disabled)change(button,button.dataset.paginationAction);
  });
  document.addEventListener('keydown',event=>{
    if(event.key==='Enter' && event.target.matches('.pagination-jump input') && !event.target.disabled){event.preventDefault();change(event.target,'jump');}
  });
  document.addEventListener('input',event=>{if(event.target.matches('.pagination-jump input'))event.target.setCustomValidity('');});
  const sessionKey=value=>value?.authenticated?JSON.stringify([true,value.uuid]):'';
  let identity=sessionKey(window.webSession);
  window.addEventListener('web-session',event=>{
    const next=sessionKey(event.detail);
    if(next!==identity){views.clear();identity=next;}
  });
  return {render,pages,clamp};
})();
