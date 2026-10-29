"use strict";
(() => {
  const $ = id => document.getElementById(id), esc = value => String(value ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
  const names = {inventory:"网络库存",crafting:"合成进度",interfaces:"接口终端",patterns:"样板终端",expanded:"增广样板终端",chain:"合成链查看器",recipes:"配方查询",device:"设备数据",machines:"机器信息"};
  let schemas = new Map(), genericView = "", selectedMachine = "", machineFilter = "all";
  const errors = {forbidden:"当前账号没有访问这个设备的权限。",web_busy:"服务器忙，请稍后重试。",device_unavailable:"设备暂时不可用。",plan_expired:"合成预览已失效，请重新计算。",cpu_unavailable:"CPU 不可用，请重新预览或选择其他 CPU。",calculation_failed:"AE 无法完成这次合成计算。",plan_not_ready:"请等待预览计算完成。",submit_failed:"AE 未接收任务，库存可能已变化。",slot_changed:"接口槽位内容已变化，请重新加载后再编码。",overwrite_required:"覆盖样板前需要确认，并重新加载槽位。",invalid_or_missing_pattern:"配方无效，或网络没有空白样板／供能不足。",invalid_pattern:"样板的数量或槽位超出原生终端限制。",interface_unavailable:"接口已断开或不再可用。",login_required:"登录已失效，请重新登录。",request_expired:"请求已过期，请重试。",item_not_found:"这件物品尚未被服务器索引。",order_log_unavailable:"订单记录服务不可用，未提交合成。",unsupported_fluid_pattern:"首版流体样板只读，请使用游戏内终端编辑。",unsupported_resource_pattern:"含其他资源的样板当前只读，请使用游戏内终端编辑。"};
  Object.assign(errors,{recipe_expired:"配方索引已更新，请刷新配方页面后重试。",unsupported_auto_recipe:"这类配方暂不能由原生装配设备自动执行。",no_matching_pattern_target:"未找到连接合适机器的接口或装配设备，未创建样板。请检查接口连接、机器配方类型、成型状态、电压、电路／模具配置；流体配方需要支持流体的接口。",pattern_interfaces_full:"匹配设备的样板槽位已满，无法继续安装样板容量卡（已达上限、升级槽已满或设备不支持），或奥术知识核心存在冲突配方。请增加合适的接口或清理槽位。",pattern_capacity_card_missing:"接口样板槽位已满，ME 网络中的样板容量卡不足或供能不足，未创建样板。请补充样板容量卡并检查网络供能后重试。",pattern_capacity_install_failed:"接口未能启用新增样板容量，未创建样板，已尝试退回空白样板和容量卡。请检查接口的升级槽。",recipe_output_changed:"选取的材料无法生成此配方产物，未创建样板。",random_recipe_output:"该产物为概率输出，不能作为自动合成的完成条件。",machine_scan_limit:"已加载机器或接口过多，请缩小网络后重试。",arcane_unavailable:"服务器未安装神秘能源的奥术装配功能。",arcane_research_required:"账号尚未完成这个奥术配方的研究，或材料不匹配。",arcane_core_missing:"请先在奥术装配室中安装知识核心。",interface_write_failed:"接口未接收样板，请检查机器连接和槽位。"});
  Object.assign(errors,{
    invalid_pattern_multiplier:"请输入有效的正整数倍数。",
    invalid_pattern_amount:"请输入有效的正整数产物数量。",
    pattern_amount_processing_only:"只有有效的加工样板可以按比例调整数量。",
    pattern_amount_fractional:"调整后原料或产物数量不是整数，请使用能保持整数比例的数量。",
    pattern_amount_overflow:"调整后的数量超出样板支持的上限，未修改样板。"
  });
  let patternAmountBusy=false, patternAmountSelection={key:"",index:0};
  const autoPatterns=new Map(), autoPatternMultipliers=new Map();
  names.transfers="网络诊断";
  names.requesters="请求终端";
  names.routes="合成线路";
  Object.assign(errors,{requester_unavailable:"请求器已卸载、被替换或离开当前网络，请刷新。",requester_changed:"请求器配置已在其他地方修改，请重新打开后编辑。",requester_busy:"该槽位正在计算或合成，请停用并等待当前任务结束后再更换材料或清空。",requester_unsupported:"服务器尚未安装支持 ME 请求器的 AE2 Fluid Craft。",requester_scan_limit:"请求器数量超出扫描上限，请缩小网络后重试。",invalid_requester_amount:"请输入 0 到 9223372036854775807 之间的整数；0 表示不请求。"});
  let requesters=[], requesterDraft=null, requesterSaving=false, requesterPickerTimer, requesterPickerEpoch=0;
  errors.unsupported_transfer_resource="网络诊断目前支持物品和流体，请选择相应材料。";
  Object.assign(errors,{
    pattern_target_unformed:"发现了对应机器，但多方块结构尚未成型，请检查结构后重试。",
    pattern_target_mode_mismatch:"对应机器当前模式不匹配。精密配方需要精密模式，普通组装配方需要组装模式；请在游戏内切换模式后重试。",
    pattern_target_conditions_unsupported:"该配方有尚未支持的机器条件，无法安全选择投放目标，请在游戏内手动配置样板。",
    pattern_target_compressor_required:"此配方需要普通压缩机或大型电动压缩机，请检查对应机器及输入总线连接。",
    pattern_target_hip_required:"该压缩配方需要热等静压装置。未找到连接可用热等静压装置的接口，请检查机器及输入总线连接。",
    pattern_target_black_hole_required:"该配方需要稳定黑洞压缩能力，不能投放到普通压缩机或热等静压装置。首版暂不自动投放到黑洞压缩机，请手动配置。",
    pattern_target_power_insufficient:"已连接的对应机器无法提供该配方所需电压；精密组装机还受到机器方块等级限制。",
    pattern_target_tier_insufficient:"精密组装机的外壳等级不足，无法执行该精密配方，请升级机器后重试。",
    pattern_target_overheated:"对应热等静压装置正在过热冷却。为避免材料损失，暂不投放该配方，请冷却后重试。",
    pattern_target_input_capacity:"对应机器的物品槽位或流体容量无法容纳该配方，请使用输入容量足够的设备。",
    pattern_target_input_path:"接口无法把配方材料送入对应机器，请检查输入面和流体路径；含流体的配方需要支持流体的接口。",
    pattern_target_catalyst_missing:"接口对应的输入总线缺少配方要求的电路、模具等不消耗物品，或虚拟电路编号不符，请在该输入端配置后重试。",
    pattern_target_special_slot:"配方要求的特殊槽物品尚未正确配置，或当前多方块特殊槽规则暂不支持自动投放，请手动检查。",
    pattern_target_ambiguous:"接口连接了多个不兼容接收端，无法确定材料去向，请调整接口连接。",
    pattern_target_changed:"投放前机器或接口连接已变化，未写入样板，请刷新后重试。"
  });
  errors.task_changed="这项任务已结束或变化，请重新预览合成或刷新后重新选择。";
  errors.web_provider_unavailable="服务器暂时无法读取这项数据，请查看 SinglePortHttpProbe 错误日志。";
  let session, devices = [], diagnostics = [], device = "", page = "inventory", busy = false, renderNeeded = false, epoch = 0, debounce, timer;
  let items = new Map(), selectedItem = "", selectedTask = "", materialKey = "", interfaces = [], tasks = [];
  let chain = {key:"",task:"",mode:"actual"}, recipeItem = "", recipePage = 0, recipeMode = "recipes", recipeData = null, planId = "", submitting = false, requestId = "";
  const search = {inventory:"",crafting:"",interfaces:"",requesters:"",picker:"",material:"",recipes:"",recipeOutput:"",recipeInput:"",chain:"",machines:""};
  const offsets = {inventory:0,interfaces:0,requesters:0,crafting:0,picker:0,machines:0};
  let sort = "name", inventoryFilter = "all", editor = null, selection = {side:"inputs",index:0}, pendingPattern = null;
  let inspectedPattern = null, taskFilter="active", materialFilter="all";
  const pickerSizes={patterns:16,expanded:14};
  let pickerObserver, observedPicker;
  let planView = null, planMissingOnly = false, planQuery = "", planSearchTimer, planSearchEpoch = 0, planSearching = false;
  const collapsedInterfaces = new Set(), openInspectorSections = new Set(['recipe']);
  const amounts = new Map(), responses = new Map(), requests = new Map(), pageSnapshots = new Map();
  let requestController = new AbortController(), renderedPage = "";
  const snapshotKey = () => device + ':' + page;
  function invalidateReads() {
    requestController.abort(); requestController = new AbortController(); requests.clear();
    busy=false; renderNeeded=false; epoch++; $("content").setAttribute("aria-busy","false");
  }
  function bytes(value) {
    const units=['B','KB','MB','GB','TB','PB','EB'];let n=Number(value || 0),i=0;
    while(n>=1024 && i<units.length-1){n/=1024;i++;}
    return window.webNumbers.full(n.toFixed(1).replace(/\.0$/, ''))+' '+units[i];
  }
  let chainDepth={up:1,down:1};
  const stockCounts = new Map();
  const remember = list => (list || []).forEach(item => {if (item && item.key) items.set(item.key,{...window.webPresentations.apply(item),count:stockCounts.get(item.key) ?? item.count});});
  function number(value) {return `<data class="number-value" value="${esc(value ?? 0)}" title="${esc(window.webNumbers.full(value))}">${esc(window.webNumbers.quantity(value))}</data>`;}
  function presentationName(item, fallback='未知物品') {return `<span ${item?.presentationKey?`data-presentation-name="${esc(item.presentationKey)}"`:''}>${esc(item?.name || fallback)}</span>`;}
  function presentationTitle(item, label='数量') {return item?.presentationKey?`data-presentation-title="${esc(item.presentationKey)}" data-presentation-quantity="${esc(item.recipeCategory?'':label+'：'+window.webNumbers.full(item.count))}" data-presentation-identity="${esc(item.recipeCategory?'':item.registry+(item.meta==null?'':':'+item.meta)+(item.tagged?' · NBT '+item.variant:''))}"`:'';}
  function icon(item, attrs = "") {const key=item?.presentationKey?`data-presentation-key="${esc(item.presentationKey)}" ${presentationTitle(item)} title="${esc(itemTooltip(item))}"`:'';return item && /^\/api\/v1\/icons\/[a-f0-9]{64}$/.test(item.icon || "") ? `<img src="${esc(item.icon)}" alt="" loading="lazy" ${key} ${attrs}>` : `<span class="item-icon" aria-hidden="true" ${key} ${attrs}>?</span>`;}
  function badge(status) {const titles={running:"运行中",paused:"已暂停",pending:"正在提交",completed:"已完成",cancelled:"已取消",failed:"提交失败",unknown:"状态待确认"};return `<span class="badge ${status === "failed" || status === "unknown" ? "warn" : status === "completed" || status === "cancelled" ? "gray" : ""}">${titles[status] || esc(status)}</span>`;}
  function itemTooltip(item, label="数量") {
    if(item.recipeCategory)return [item.name,...(item.description || [])].join('\n');
    return `${item.name}
${label}：${window.webNumbers.full(item.count)}
${item.registry}${item.meta==null?'':':'+item.meta}${item.tagged ? "\nNBT " + item.variant : ""}${item.description?.length?'\n'+item.description.join('\n'):''}`;
  }
  function itemCard(item, action="item") {
    const title=esc(itemTooltip(item,action==="item"?"库存数量":"数量"));
    return `<button class="item-card ${selectedItem === item.key ? "active" : ""}" data-node-key="${action}:${esc(item.key)}" data-do="${action}" data-key="${esc(item.key)}" ${presentationTitle(item,action==='item'?'库存数量':'数量')} title="${title}">${icon(item)}<span class="info"><strong ${presentationTitle(item,action==='item'?'库存数量':'数量')} title="${title}">${presentationName(item)}</strong><small>${esc(item.registry)}</small><span class="quantity">${number(item.count)}</span>${item.craftable ? '<span class="badge">可合成</span>' : ''}</span></button>`;
  }
  function slot(item, attrs="", active=false) {return `<button class="slot ${item ? "" : "empty-slot"} ${active ? "active" : ""}" ${attrs} ${presentationTitle(item)} title="${esc(item?.name || '空槽位')}${item?' · 数量 '+esc(window.webNumbers.full(item.count)):''}">${item ? icon(item) + `<small>${presentationName(item)}</small><span class="amount">${number(item.count)}</span>` : "+"}</button>`;}
  function toast(message) {$('toast').textContent = message; $('toast').hidden=false;clearTimeout(timer);timer=setTimeout(()=>$('toast').hidden=true,5500);}
  function reportError(error){if(error.name!=='AbortError')toast(error.message);}
  async function api(path, params, action=false, signal) {
    if(!action && params) path += "?" + new URLSearchParams(params);
    const cached=responses.get(path), ttl=path.includes('/views/tasks')||path.includes('/views/requesters')||path.includes('/views/inventory')||path.includes('/views/state')||path.includes('/views/transfers')||path.startsWith('devices/overview')?1200:path.includes('/views/plan')?0:10000;
    if(!action && !path.includes("sync=1") && cached && Date.now()-cached.at<ttl)return cached.data;
    const existing=requests.get(path);
    if(!action && existing && !existing.signal?.aborted)return existing.promise;
    const opts={credentials:"same-origin",cache:"no-store"};
    if(action) Object.assign(opts,{method:"POST",headers:{"Content-Type":"application/json","X-CSRF-Token":session.csrf},body:JSON.stringify(params || {})});
    else if(path.startsWith('devices/')||path.startsWith('catalog/'))opts.signal=signal||requestController.signal;
    const promise=(async()=>{
      const response=await fetch("/api/v1/"+path,opts), json=await response.json();
      if(opts.signal?.aborted)throw new DOMException('Inventory view changed','AbortError');
      const result=window.webPresentations.accept(json);
      if(!response.ok) {if(response.status===401) window.webAccountRefresh();
        if([401,403,404].includes(response.status)&&path.includes('/views/requesters')){requesters=[];pageSnapshots.clear();if(page==='requesters')replaceContent(heading()+`<div class="empty">${esc(errors[result.error] || result.error)}</div>`);}
        if([401,403,404].includes(response.status)&&path.includes('/views/inventory')){const id=path.split('/')[1];window.webInventory?.drop(id);if(id===device){invalidateReads();items.clear();stockCounts.clear();pageSnapshots.clear();selectedItem='';replaceContent(`<div class="empty">${esc(errors[result.error] || result.error)}</div>`);}}
        const error=new Error(errors[result.error] || result.error || "请求失败");error.status=response.status;throw error;}
      if(action){responses.clear();pageSnapshots.clear();}
      else if(!path.includes("sync=1")) {if(responses.size>80)responses.delete(responses.keys().next().value);responses.set(path,{at:Date.now(),data:result});}
      return result;
    })();
    const entry={promise,signal:opts.signal};if(!action)requests.set(path,entry);
    try{return await promise;}finally{if(requests.get(path)===entry)requests.delete(path);}
  }
  const inventoryFetch=id=>(input,signal)=>api(`devices/${id}/views/inventory`,input,false,signal);
  const view=(name,params={})=>name==='inventory' && window.webInventory ? window.webInventory.view(device,params,inventoryFetch(device)) : api(`devices/${device}/views/${name}`,params), action=(name,input)=>api(`devices/${device}/actions/${name}`,input,true);
  function heading(subtitle="") {return `<div class="page-heading"><div><h1>${names[page]}</h1><p>${subtitle || "中文、拼音全拼及首字母均可搜索"}</p></div><button data-do="refresh">↻ 刷新</button></div>`;}
  function headingSearch(key, placeholder) {return `<div class="page-heading heading-search"><h1>${names[page]}</h1><div class="search-field"><span aria-hidden="true">⌕</span>${searchBox(key,placeholder)}</div><button data-do="refresh" aria-label="刷新页面">↻</button></div>`;}
  function searchBox(key,placeholder="搜索物品、拼音或模组…") {return `<input id="search-${key}" class="search" data-search="${key}" value="${esc(search[key])}" placeholder="${placeholder}" aria-label="${placeholder}" maxlength="200">`;}
  function pagination(total,kind,size) {
    const currentPage=page,currentDeviceId=device;
    return window.webPagination.render({key:kind,total,size,page:Math.floor(offsets[kind]/size),summary:`共 ${number(total)} 项`,
      previousAttrs:`data-do="prev" data-kind="${kind}"`,nextAttrs:`data-do="next" data-kind="${kind}"`,
      current:()=>page===currentPage && device===currentDeviceId && !!session?.authenticated,
      change:async target=>{offsets[kind]=target*size;invalidateReads();await render();}
    });
  }
  async function pagedRead(kind,size,load,stamp) {
    let data=await load();
    if(stamp!==epoch)return data;
    const last=window.webPagination.clamp(Math.floor(offsets[kind]/size),window.webPagination.pages(data.total,size))*size;
    if(last!==offsets[kind]){offsets[kind]=last;data=await load();}
    return data;
  }
  function recipePagination(data,size,suffix) {
    const selected=recipeItem,currentDeviceId=device;
    return window.webPagination.render({key:'recipes',total:data.total,size,page:recipePage,suffix,
      summary:recipeItem?`共 ${number(data.total)} 个配方${data.indexing?' · 索引中':''}`:`共 ${number(data.matchedTotal ?? data.total)} 种物品 / 流体 · ${number(data.total)} 项`,
      previousAttrs:'data-do="recipe-prev"',nextAttrs:'data-do="recipe-next"',
      current:()=>page==='recipes' && recipeItem===selected && device===currentDeviceId && !!session?.authenticated,
      change:async target=>{recipePage=target;invalidateReads();await render();document.getElementById('recipe-results')?.scrollIntoView({block:'start'});}
    });
  }
  function details(item, mode="inventory") {
    if(!item) return `<aside class="panel detail"><h3>物品详情</h3><p class="muted small">选择物品查看详情、配方或合成链。</p></aside>`;
    return `<aside class="panel detail detail-${mode}"><div class="detail-item" ${presentationTitle(item,mode==="inventory"?"库存数量":"数量")} title="${esc(itemTooltip(item,mode==="inventory"?"库存数量":"数量"))}">${icon(item)}<div><strong>${presentationName(item)}</strong><small>${esc(item.registry)}</small></div></div><table class="properties"><tr class="stock-property"><td>库存数量</td><td>${number(item.count)}</td></tr><tr><td>可合成</td><td>${item.craftable?'<span class="badge">可合成</span>':'<span class="muted">不可合成</span>'}</td></tr><tr><td>模组</td><td>${esc(item.mod || (item.fluid ? "流体" : ""))}</td></tr><tr><td>物品类型</td><td>${esc(item.resourceType==='essentia'?'源质':item.resourceTypeName || (item.fluid?'流体':'物品'))}</td></tr><tr><td>注册名</td><td>${esc(item.registry)}${item.meta==null?'':':'+esc(item.meta)}</td></tr>${item.tagged ? `<tr><td>NBT 变体</td><td>${esc(item.variant)}</td></tr>` : ""}</table>${mode==="inventory" ? `<label for="craft-amount">合成数量</label><div class="quantity-input"><button data-do="amount" data-delta="-1" aria-label="减少合成数量">−</button><input id="craft-amount" type="number" min="1" max="1000000000" value="${esc(amounts.get(item.key) ?? '1')}"><button data-do="amount" data-delta="1" aria-label="增加合成数量">+</button></div><button class="primary" data-do="preview" data-key="${esc(item.key)}" ${!item.craftable || !currentDevice()?.canCraft ? "disabled" : ""}>预览合成</button>` : ""}<button class="secondary" data-do="recipe" data-key="${esc(item.key)}">查看配方</button>${!item.resourceType?`<button class="secondary" data-do="transfers" data-key="${esc(item.key)}">诊断网络传输</button>`:''}<button class="detail-chain-link" data-do="chain" data-key="${esc(item.key)}" data-task="${esc(mode==="task" ? selectedTask : "")}">查看合成链 →</button>${mode==="inventory" ? '<div class="notice"><strong>合成产物留在当前 ME 网络中。</strong><p>合成完成后，产物将存储在该网络的存储设备内。</p></div>' : ''}</aside>`;
  }
  function currentDevice() {return devices.find(d=>d.id===device);}
  function syncNavigation() {
    const type=currentDevice()?.type, machine=type==='gregtech:machine', generic=type && !['factoryautomation:ae','gregtech:machine'].includes(type);
    for(const link of document.querySelectorAll('.sidebar a[data-page]')) {
      const target=link.dataset.page;
      link.hidden=['machines','routes'].includes(target)?false:generic?!['recipes','device'].includes(target):machine?target!=='recipes':target==='device';
    }
    if(generic && !['recipes','routes','device','machines'].includes(page) || machine && !['recipes','routes','machines'].includes(page) || !generic && page==='device') {
      page=generic?'device':machine?'machines':'inventory';epoch++;location.hash=page;
    }
    for(const link of document.querySelectorAll('.sidebar a[data-page]')) link.classList.toggle('active',link.dataset.page===page);
  }
  function watchPicker() {
    const element=['patterns','expanded'].includes(page)?$('content').querySelector('.picker .inventory'):null;
    if(observedPicker===element)return;
    pickerObserver?.disconnect();observedPicker=element;
    if(!element)return;
    pickerObserver=new ResizeObserver(()=>{
      if(!element.isConnected || !['patterns','expanded'].includes(page))return;
      const fits=matchMedia('(min-width:1151px) and (min-height:900px)').matches;
      let size=page==='expanded'?14:16;
      if(fits && element.clientHeight){
        const style=getComputedStyle(element), columns=style.gridTemplateColumns.split(' ').length;
        const gap=parseFloat(style.rowGap)||0, row=108;
        size=Math.min(100,columns*Math.max(1,Math.ceil((element.clientHeight+gap)/(row+gap))));
      }
      if(size===pickerSizes[page])return;
      pickerSizes[page]=size;offsets.picker=Math.floor(offsets.picker/size)*size;
      render();
    });
    pickerObserver.observe(element);
  }
  function replaceContent(html) {
    const root=$('content'),samePage=renderedPage===snapshotKey();
    const focused=document.activeElement,id=focused?.id;
    let start=null,end=null;try{start=focused?.selectionStart;end=focused?.selectionEnd;}catch{}
    const scrolls=samePage?[...root.querySelectorAll('.task-list,.material-grid-scroll,.table-scroll,.interface-list,.chain-canvas-scroll,.picker .inventory,.machine-inspector')].map(el=>[el,el.scrollTop,el.scrollLeft]):[];
    const target=root.cloneNode(false);target.innerHTML=html;
    morphdom(root,target,{childrenOnly:true,
      getNodeKey:node=>node.id || (node.dataset?.provider?'provider:'+node.dataset.provider:node.dataset?.nodeKey),
      onBeforeElUpdated:(from,to)=>{
        if(from.id==="chain-viewport" && from.dataset.layout===to.dataset.layout)return false;
        if(from.id==="transfer-viewport" && from.dataset.layout===to.dataset.layout)return false;
        if(from.isEqualNode(to))return false;
        if(from===document.activeElement && /^(INPUT|TEXTAREA)$/.test(from.tagName)) {to.value=from.value;to.setAttribute('value',from.value);}
        return true;
      }
    });
    if(page!=="chain")window.webChainGraph.destroy();
    if(page!=="transfers")window.webTransfers.leave();
    scrolls.forEach(([el,top,left])=>{if(el.isConnected){el.scrollTop=top;el.scrollLeft=left;}});
    if(id && $(id) && samePage){$(id).focus({preventScroll:true});try{$(id).setSelectionRange(start,end);}catch{}}
    renderedPage=snapshotKey();pageSnapshots.set(renderedPage,html);window.webPresentations.scan();watchPicker();
  }
  async function directory() {
    const previous=device, stamp=epoch, data=await api("devices");
    if(stamp!==epoch || !session?.authenticated)return;
    devices=data.devices || [];
    diagnostics=data.diagnostics || [];
    if(!schemas.size){const types=await api('device-types');if(stamp!==epoch || !session?.authenticated)return;schemas=new Map((types.types || []).map(type=>[type.type,type]));}
    if(!devices.some(d=>d.id===device)) device=(devices.find(d=>d.type==='factoryautomation:ae') || devices[0])?.id || "";
    if(previous && previous!==device){window.webInventory?.drop(previous);invalidateReads();responses.clear();pageSnapshots.clear();stockCounts.clear();items.clear();selectedItem="";selectedTask="";materialKey="";editor=null;chain={key:"",task:"",mode:"actual"};}
    $('networks').innerHTML=devices.map(d=>`<option value="${esc(d.id)}">${esc(d.name)} · ${esc(d.location)}</option>`).join("");
    $('networks').value=device;$('networks').hidden=!devices.length;$('connection').textContent=device ? (currentDevice().teamOnly ? "● 在线 · 同团队" : currentDevice().type==="factoryautomation:ae" ? "● 在线 · AE 权限" : "● 在线 · 已授权") : "暂无可访问的网络";
    syncNavigation();
  }
  async function render() {
    if(!session?.authenticated) return;
    if(busy){renderNeeded=true;return;}
    busy=true; const stamp=epoch;$('content').dataset.page=page;$('content').setAttribute('aria-busy','true');
    try {
      if(!device && !["recipes","routes","machines"].includes(page)) {
        const statuses=diagnostics.map(row=>`<article class="network-diagnostic"><strong>${esc(row.name)}</strong><small>维度 ${esc(row.dimension)} · ${esc(row.location)}</small><p>${esc(row.message)}</p><code>${esc(row.status)}</code></article>`).join("");
        const explanation=statuses ? `<p>以下是绑定玩家本人放置的接口状态：</p><div class="network-diagnostics">${statuses}</div>` : !schemas.has("factoryautomation:ae") ? `<p>服务器没有注册 AE 网页接口服务。请确认 Factory Automation 与更新服务的版本匹配，并查看服务器的 AE web bridge 日志。</p>` : `<p>当前游戏身份 ${esc(session.name)} 没有可显示的接口。请确认接口由这个玩家放置、所在区块保持加载。<br>默认仅同团队可访问，同时检查 AE 读取权限；你自己接口的拒绝原因会显示在这里。</p>`;
        replaceContent(heading()+`<div class="empty"><h2>尚无可访问的 AE 网络</h2>${explanation}<button data-do="directory">重新查找网络</button></div>`);return;
      }
      if(page==="inventory") {
        if(!$('content').textContent.trim())replaceContent(headingSearch("inventory","搜索名称、描述或注册名 · 支持拼音")+'<div class="loading">正在读取库存…</div>');
        const data=await pagedRead('inventory',60,()=>view("inventory",{q:search.inventory,offset:offsets.inventory,limit:60,sort,filter:inventoryFilter,selected:selectedItem}),stamp);if(stamp!==epoch)return;
        if(page==='inventory')data.items.forEach(i=>stockCounts.set(i.key,i.count));remember(data.items);if(data.selected){stockCounts.set(data.selected.key,data.selected.count);remember([data.selected]);}if(data.selected===null)selectedItem='';if(!selectedItem)selectedItem=data.items[0]?.key || "";const chosen=items.get(selectedItem);
        replaceContent(headingSearch("inventory","搜索名称、描述或注册名 · 支持拼音")+`<div class="layout inventory-layout"><section class="inventory-workspace"><div class="inventory-toolbar"><div class="tabs">${[["all","全部"],["stored","有库存"],["craftable","可合成"]].map(([key,title])=>`<button class="${inventoryFilter===key?"selected":""}" data-do="filter" data-filter="${key}">${title}</button>`).join("")}</div><label class="sort-control">排序：<select id="sort" aria-label="库存排序"><option value="name" ${sort==="name"?"selected":""}>名称</option><option value="count" ${sort==="count"?"selected":""}>库存数量</option></select></label>${pagination(data.total,"inventory",60)}</div><div class="inventory">${data.items.map(i=>itemCard(i)).join("") || `<div class="empty">${data.syncing?'库存仍在同步，请稍候…':'未找到匹配物品'}</div>`}</div><p class="muted small" data-inventory-sync="${data.syncing?'pending':'complete'}">${data.syncError?'同步暂时中断，已显示收到的库存，将自动重试。':data.syncing?`正在同步库存：已收到 ${data.received} / ${data.types} 种，搜索结果会继续更新。`:'已开启同步的游戏客户端会同步名称与描述，并按需提供图标。'}</p></section>${details(chosen)}</div>`);
      } else if(page==="interfaces") {
        await renderInterfaces(stamp);
      } else if(page==="requesters") {
        await renderRequesters(stamp);
      } else if(page==="patterns" || page==="expanded") await renderEditor(stamp);
      else if(page==="crafting") await renderTasks(stamp);
      else if(page==="chain") await renderChain(stamp);
      else if(page==="transfers") {await window.webGraphLibraries?.();if(stamp!==epoch)return;await window.webTransfers.render({
        device,api,view,esc,icon,presentationName,number,replace:replaceContent,render,fresh:()=>responses.clear(),
        current:()=>stamp===epoch && page==="transfers" && !!session?.authenticated
      });}
      else if(page==="recipes") await renderRecipes(stamp);
      else if(page==="routes") await window.webRecipePlanner.render({api,esc,icon,presentationName,number,remember,replace:replaceContent,render,reportError,current:()=>stamp===epoch && page==='routes' && !!session?.authenticated});
      else if(page==="device") await renderDevice(stamp);
      else if(page==="machines") await renderMachines(stamp);
    } catch(error) {if(stamp===epoch && error.name!=="AbortError"){reportError(error);if(page==='requesters'||!$('content').textContent.trim()) replaceContent(heading()+`<div class="empty">${esc(error.message)}</div>`);}}
    finally {if(stamp===epoch){busy=false;$('content').setAttribute('aria-busy','false');if(renderNeeded && session?.authenticated){renderNeeded=false;queueMicrotask(render);}}}
  }
  const canManageRequesters=()=>currentDevice()?.canEdit && currentDevice()?.canCraft;
  const requesterStates={None:'未启用',Idle:'待机',Craft:'计算 / 合成中',Export:'等待存入网络',Error:'计算失败',NotFound:'没有可用样板',CantCraft:'无法提交合成'};
  async function renderRequesters(stamp) {
    const data=await pagedRead('requesters',20,()=>view('requesters',{q:search.requesters,offset:offsets.requesters,limit:20}),stamp);if(stamp!==epoch)return;
    requesters=data.requesters || [];
    replaceContent(headingSearch('requesters','搜索请求器、位置或请求材料 · 支持拼音…')+`<p class="muted">管理当前 ME 网络中的请求器；库存低于目标时，由游戏内请求器自动补货。</p><section class="requester-workspace"><div class="toolbar"><span class="muted">${number(data.total)} 台请求器</span></div>${!canManageRequesters()?'<div class="notice">当前为只读模式。编辑请求器需要 AE 建造和合成权限。</div>':''}<div class="requester-list">${requesters.map(r=>`<article class="panel requester-card" id="requester-${esc(r.id)}"><div class="requester-title"><div><h2>${esc(r.name)}</h2><small class="muted">维度 ${esc(r.dimension)} · ${esc(r.location)}</small></div><span class="badge ${r.active?'':'gray'}">${r.active?'在线':'未激活'}</span></div><div class="requester-slots">${r.slots.map(s=>{remember([s.item]);return `<button class="requester-slot ${s.item?'':'requester-empty'}" data-do="requester-edit" data-requester="${esc(r.id)}" data-slot="${s.slot}" aria-label="${esc(r.name)} 槽位 ${s.slot+1}" ${!canManageRequesters()?'disabled':''}><small>槽位 ${s.slot+1}</small><div class="requester-resource">${s.item?icon(s.item):'<span class="item-icon">＋</span>'}<strong>${presentationName(s.item,'配置请求材料')}</strong></div>${s.item?`<dl><div><dt>目标库存${s.item.fluid?' (mB)':s.item.unit?' ('+esc(s.item.unit)+')':''}</dt><dd>${number(s.quantity)}</dd></div><div><dt>单次请求</dt><dd>${number(s.batch)}</dd></div></dl><span class="badge ${s.enabled?'':'gray'}">${s.enabled?(requesterStates[s.state]||esc(s.state)):'已停用'}</span>`:'<span class="muted">空槽</span>'}</button>`;}).join('')}</div></article>`).join('')||'<div class="empty">未找到匹配的已加载 ME 请求器。请确认请求器连接到当前网络，且所在区块保持加载。</div>'}</div>${pagination(data.total,'requesters',20)}</section>`);
  }
  function showRequesterDraft() {
    const draft=requesterDraft;if(!draft)return;
    const item=draft.item, unit=item?.fluid?'（mB）':item?.unit?'（'+esc(item.unit)+'）':'';
    $('modal-title').textContent=draft.name+' · 槽位 '+(draft.slot+1);
    $('modal-body').innerHTML=`<div class="requester-editor"><div class="requester-resource">${item?icon(item):''}<strong>${presentationName(item,'请选择请求材料')}</strong></div><div class="requester-fields"><label>目标库存量${unit}<input id="requester-quantity" type="text" inputmode="numeric" maxlength="19" aria-describedby="requester-quantity-preview" value="${esc(draft.quantity)}"><output id="requester-quantity-preview" class="requester-amount-preview" for="requester-quantity" aria-live="polite"></output></label><label>单次请求量${unit}<input id="requester-batch" type="text" inputmode="numeric" maxlength="19" aria-describedby="requester-batch-preview" value="${esc(draft.batch)}"><output id="requester-batch-preview" class="requester-amount-preview" for="requester-batch" aria-live="polite"></output></label></div><label class="requester-enable"><input id="requester-enabled" type="checkbox" ${draft.enabled?'checked':''}>启用自动请求</label><p class="muted small">库存低于目标时，每次按“单次请求量”补货。任一数量为 0 时不发起请求；停用后已提交的任务继续完成。</p><div class="requester-actions"><button class="primary" data-do="requester-save" ${!item?'disabled':''}>保存配置</button><button data-do="requester-clear" ${!draft.originalItem?'disabled':''}>清空槽位</button><button data-do="close">取消</button></div><details class="requester-picker" ${item?'':'open'}><summary>选择或更换材料</summary><input id="requester-item-search" type="search" placeholder="搜索物品、流体或拼音…" aria-label="搜索请求材料" maxlength="200"><div id="requester-picker-results"></div></details></div>`;
    updateRequesterAmountPreviews();
    if(!$('modal').open)$('modal').showModal();window.webPresentations.scan();
    loadRequesterPicker().catch(reportError);
  }
  function updateRequesterAmountPreviews() {
    for(const field of ['quantity','batch']) {
      const input=$('requester-'+field), output=$('requester-'+field+'-preview');if(!input || !output)continue;
      const value=input.value;
      output.textContent=!/^(0|[1-9][0-9]{0,18})$/.test(value)?'请输入非负整数':BigInt(value)>9223372036854775807n?'数量超出上限':value==='0'?'0（不发起请求）':window.webNumbers.chinese(value)+(requesterDraft?.item?.fluid?' mB':requesterDraft?.item?.unit?' '+requesterDraft.item.unit:'');
    }
  }
  async function loadRequesterPicker(targetPage=0) {
    const draft=requesterDraft, stamp=++requesterPickerEpoch;if(!draft||!$('modal').open)return;
    const q=$('requester-item-search')?.value || '';
    const data=await api('catalog/items',{q,page:targetPage,limit:12,type:'all',groups:'0'});
    if(stamp!==requesterPickerEpoch || requesterDraft!==draft || !$('modal').open || device!==draft.device)return;
    remember(data.items);const root=$('requester-picker-results');if(!root)return;
    root.innerHTML=`<div class="requester-picker-items">${(data.items || []).map(i=>`<button data-do="requester-pick" data-key="${esc(i.key)}">${icon(i)}<span>${presentationName(i)}</span>${i.fluid?'<small>流体</small>':''}</button>`).join('') || '<p class="muted">未找到材料</p>'}</div>`+window.webPagination.render({key:'requester-picker',total:data.total,size:12,page:targetPage,current:()=>requesterDraft===draft&&$('modal').open&&device===draft.device,change:target=>loadRequesterPicker(target)});
    window.webPresentations.scan();
  }
  async function saveRequester(operation) {
    const draft=requesterDraft;if(!draft || requesterSaving || !canManageRequesters() || draft.device!==device)return;
    const quantity=$('requester-quantity').value,batch=$('requester-batch').value;
    if(operation==='save' && [quantity,batch].some(value=>!/^(0|[1-9][0-9]{0,18})$/.test(value)||BigInt(value)>9223372036854775807n))throw new Error(errors.invalid_requester_amount);
    requesterSaving=true;document.querySelectorAll('.requester-editor button,.requester-editor input').forEach(el=>el.disabled=true);
    try {
      await api(`devices/${draft.device}/actions/requester-update`,{requester:draft.requester,slot:draft.slot,revision:draft.revision,operation,key:draft.item?.key || '',quantity,batch,enabled:$('requester-enabled').checked},true);
      if(requesterDraft===draft && device===draft.device && session?.authenticated){$('modal').close();requesterDraft=null;toast(operation==='clear'?'请求槽位已清空。':'请求器配置已保存。');await render();}
    } catch(error) {
      if(requesterDraft===draft && [401,403,409].includes(error.status)){$('modal').close();requesterDraft=null;responses.clear();if(page==='requesters')await render();}
      throw error;
    } finally {requesterSaving=false;document.querySelectorAll('.requester-editor button,.requester-editor input').forEach(el=>el.disabled=false);}
  }
  function patternAmountTools(draft,provider) {
    const outputs=(draft.outputs||[]).map((item,index)=>({item,index})).filter(row=>row.item);
    if(draft.invalid || draft.crafting || !outputs.length)return '';
    const key=`${device}:${provider.id}:${inspectedPattern.slot}`;
    const selected=outputs.find(row=>patternAmountSelection.key===key && row.index===patternAmountSelection.index)||outputs[0];
    patternAmountSelection={key,index:selected.index};
    const disabled=patternAmountBusy || !currentDevice()?.canEdit?'disabled':'';
    return `<section class="pattern-amount-tools" data-interface="${esc(provider.id)}" data-slot="${inspectedPattern.slot}" data-expected-key="${esc(draft.expectedKey)}"><div class="pattern-scale-buttons"><button data-do="pattern-amount" data-operation="double" ${disabled}>×2</button><button data-do="pattern-amount" data-operation="halve" ${disabled}>÷2</button></div><label for="pattern-output">编辑产物数量</label><select id="pattern-output" ${disabled}>${outputs.map(({item,index})=>`<option value="${index}" data-count="${esc(item.count)}" ${index===selected.index?'selected':''}>${esc(item.name)}${item.fluid?'（mB）':''}</option>`).join('')}</select><div class="pattern-amount-input"><input id="pattern-output-count" type="text" inputmode="numeric" pattern="[0-9]+" maxlength="19" value="${esc(selected.item.count)}" aria-label="目标产物数量" ${disabled}><button data-do="pattern-amount" data-operation="set" ${disabled}>应用</button></div><small class="muted">原料与所有产物同步按比例调整，直接保存到接口。</small></section>`;
  }
  async function renderInterfaces(stamp) {
    const data=await pagedRead('interfaces',20,()=>view('interfaces',{q:search.interfaces,offset:offsets.interfaces,limit:20}),stamp);if(stamp!==epoch)return;interfaces=data.interfaces;
    if(!inspectedPattern){const first=interfaces.find(i=>i.slots.some(s=>s.item));if(first)inspectedPattern={interface:first.id,slot:first.slots.find(s=>s.item).slot};}
    const provider=interfaces.find(i=>i.id===inspectedPattern?.interface),target=provider?.slots.find(s=>s.slot===inspectedPattern.slot);
    let draft=null;if(target?.item){draft=await view('pattern',inspectedPattern);if(stamp!==epoch)return;remember(draft.inputs);remember(draft.outputs);}
    const product=draft?.outputs?.find(Boolean),flow=(list)=>`<div class="pattern-material-list">${(list||[]).filter(Boolean).map(i=>`<button data-do="recipe" data-key="${esc(i.key)}">${icon(i)}<strong>${presentationName(i)}</strong><span>× ${number(i.count)}</span><b>›</b></button>`).join('')}</div>`;
    const detail=draft?`<aside class="panel detail interface-detail"><div class="detail-heading"><h2>样板详情</h2><span class="badge ${draft.crafting?'':'blue'}">${draft.crafting?'工作台样板':'加工样板'}</span></div><div class="detail-item">${icon(product)}<div><strong>${presentationName(product,'未知产物')}</strong><p class="muted">× ${number(product?.count)}</p><small>来源：${esc(provider.name)}<br>槽位：${inspectedPattern.slot+1}</small></div></div>${patternAmountTools(draft,provider)}<h3>原材料</h3>${flow(draft.inputs)}<div class="flow-down">↓</div><h3>产品</h3>${flow(draft.outputs)}<div class="notice">点击原材料可查询其配方。</div>${product?`<button class="primary" data-do="recipe" data-key="${esc(product.key)}">查看配方</button>`:''}<button class="secondary" data-do="load-pattern" data-interface="${esc(provider.id)}" data-slot="${inspectedPattern.slot}">在样板终端编辑</button></aside>`:`<aside class="panel detail interface-detail"><h2>样板详情</h2><div class="empty">点击接口中的样板，查看原材料和产品。</div></aside>`;
    const machine='<svg class="machine-icon" viewBox="0 0 56 64" aria-hidden="true"><path fill="#81969f" stroke="#425763" stroke-width="2" d="m28 2 25 13v32L28 62 3 47V15Z"/><path fill="#a6b7bd" stroke="#425763" stroke-width="2" d="m28 2 25 13-25 14L3 15Z"/><path fill="#506976" stroke="#425763" stroke-width="2" d="M28 29v33l25-15V15Z"/><path fill="#31454e" d="m10 25 11 6v19l-11-6Zm24 10 13-7v12l-13 7Z"/><path fill="#8bafa7" d="m13 33 5 3v7l-5-3Zm24 2 6-3v6l-6 3Z"/></svg>';
    replaceContent(heading('按机器查看网络中的样板。')+`<div class="layout interfaces-layout"><section><div class="toolbar interface-toolbar"><div class="search-field">${searchBox('interfaces','搜索机器、样板产物或拼音…')}</div><span class="muted">${number(data.total)} 个接口</span></div><div class="interface-list">${interfaces.map(p=>`<details class="panel interface-card" data-provider="${esc(p.id)}" ${collapsedInterfaces.has(p.id)?'':'open'}><summary class="interface-title"><span class="disclosure">›</span>${p.display?icon(p.display,'class="machine-icon"'):machine}<div><strong>${esc(p.name)}</strong><small>位置：${esc(p.location)} · 优先级 ${p.priority}</small></div><span>${p.slots.filter(s=>s.item).length} 张样板</span></summary><div class="slots" style="grid-template-columns:repeat(${Math.min(12,Math.max(1,p.rowSize))},minmax(0,1fr))">${p.slots.map(s=>{remember([s.item,...(s.outputs||[])]);return slot(s.outputs?.[0] || s.item,`data-do="inspect-pattern" data-interface="${esc(p.id)}" data-slot="${s.slot}" ${s.item?'':'disabled'}`,inspectedPattern?.interface===p.id&&inspectedPattern?.slot===s.slot);}).join('')}</div></details>`).join('') || '<div class="empty">暂无匹配的已加载接口</div>'}</div>${pagination(data.total,'interfaces',20)}</section>${detail}</div>`);
  }
  async function renderMachines(stamp) {
    if(!schemas.has('gregtech:machine')) {
      replaceContent(heading('查看安装网页信息覆盖板的机器。')+'<div class="empty"><h2>机器信息服务尚未就绪</h2><p>请更新服务器的更新服务 mod，并在 GT 机器或多方块控制器上安装网页信息覆盖板。</p></div>');return;
    }
    const data=await pagedRead('machines',24,()=>api('devices/overview',{type:'gregtech:machine',q:search.machines,filter:machineFilter,offset:offsets.machines,limit:24}),stamp);if(stamp!==epoch)return;
    const machines=data.machines || [];
    if(!machines.some(m=>m.id===selectedMachine))selectedMachine=machines[0]?.id || '';
    let selected=null;
    if(selectedMachine){
      try{selected=await api(`devices/${selectedMachine}/views/state`);}
      catch(error){if(stamp!==epoch)return;selected=null;reportError(error);}
      if(stamp!==epoch)return;
    }
    const titles={running:'运行中',idle:'待机',disabled:'已关闭',shutdown:'故障停机',unknown:'状态未提供'};
    const state=m=>`<span class="machine-state ${esc(m.status)}">${esc(titles[m.status] || titles.unknown)}</span>`;
    const title=m=>m.display?presentationName(m.display):esc(m.name);
    const percent=m=>Math.max(0,Math.min(100,Number(m.progressTicks)/Number(m.durationTicks)*100));
    const progress=m=>BigInt(m.durationTicks || 0)>0?`<div class="machine-progress-label"><span>加工进度</span><b>${percent(m).toFixed(1)}%</b></div><div class="progress"><div style="width:${percent(m)}%"></div></div><p class="small muted">${number(m.progressTicks)} / ${number(m.durationTicks)} tick</p>`:'<p class="small muted">当前没有加工配方</p>';
    const energy=m=>BigInt(m.capacity || 0)>0?`<div class="machine-energy"><span>本机储能</span><strong>${number(m.energy)} / ${number(m.capacity)} EU</strong></div>`:'';
    const cards=machines.map(m=>`<button class="panel machine-card ${selectedMachine===m.id?'active':''}" data-do="machine" data-id="${esc(m.id)}" data-node-key="machine:${esc(m.id)}"><div class="machine-card-heading">${icon(m.display)}<div><h2>${title(m)}</h2>${m.label?`<small>${esc(m.label)}</small>`:''}</div>${state(m)}</div><p class="machine-location">维度 ${esc(m.dimension)} · ${esc(m.location)}</p>${progress(m)}${energy(m)}<span class="text-link">查看机器信息 →</span></button>`).join('');
    const contents=(list,fluid)=>list.map(i=>`<div class="machine-content-row" data-node-key="content:${fluid?'tank:'+i.tank:'slot:'+i.slot}">${icon(i)}<div><strong>${presentationName(i)}</strong><small>${fluid?'储罐 '+i.tank:'槽位 '+i.slot}</small></div><b>${number(i.count)}${fluid&&BigInt(i.capacity || 0)>0?` / ${number(i.capacity)}`:''}${fluid?' mB':''}</b></div>`).join('');
    const inspector=selected?`<aside class="panel machine-inspector"><div class="machine-card-heading">${icon(selected.display)}<h2>${title(selected)}</h2></div><div class="machine-inspector-status">${state(selected)}<span>只读</span></div>${selected.shutdownReason?`<div class="notice">停机原因：${esc(selected.shutdownReason)}</div>`:''}<p class="machine-location">维度 ${esc(selected.dimension)} · ${esc(selected.location)}</p>${progress(selected)}${energy(selected)}<table class="properties"><tr><td>平均输入</td><td>${number(selected.inputRate)} EU/t</td></tr><tr><td>平均输出</td><td>${number(selected.outputRate)} EU/t</td></tr></table><h3>机器原生信息</h3><div class="machine-native-info">${(selected.info || []).map(line=>`<p>${esc(line)}</p>`).join('') || `<p class="muted">${selected.infoUnavailable?'机器暂时无法提供信息，请稍后刷新。':'这台机器没有提供额外信息。'}</p>`}</div><h3>本机物品槽位</h3>${contents(selected.items || [],false) || '<p class="muted small">没有可显示的物品</p>'}${selected.inventoryTruncated?'<p class="notice">物品槽位较多，仅展示前 256 个槽位。</p>':''}<h3>本机流体储罐</h3>${contents(selected.fluids || [],true) || '<p class="muted small">没有可显示的流体</p>'}<p class="small muted">多方块的总线及仓室请分别安装覆盖板查看；原生信息由机器自身提供。</p></aside>`:'<aside class="panel machine-inspector"><h2>机器详情</h2><p class="muted">选择机器查看运行信息。</p></aside>';
    replaceContent(heading('安装网页信息覆盖板即可查看；默认仅放置者及其团队可见。')+`<div class="toolbar machine-toolbar"><div class="search-field">${searchBox('machines','搜索机器名称、描述或坐标 · 支持拼音…')}</div><div class="tabs">${[['all','全部'],['running','运行中'],['idle','待机'],['disabled','已关闭'],['shutdown','故障停机']].map(([key,label])=>`<button data-do="machine-filter" data-filter="${key}" class="${machineFilter===key?'selected':''}">${label}</button>`).join('')}</div></div><div class="machine-layout"><section><div class="machine-grid">${cards || '<div class="empty"><h2>暂无可显示的机器</h2><p>将“网页信息覆盖板”安装在 GT 机器或控制器上，并保持区块加载。螺丝刀可切换网页展示；无团队时仅安装者本人可见。</p></div>'}</div>${pagination(data.total,'machines',24)}</section>${inspector}</div>`);
  }
  async function renderDevice(stamp) {
    const schema=schemas.get(currentDevice()?.type) || {}, views=(Array.isArray(schema.views)?schema.views:[]).filter(v=>v && typeof v.id==='string' && /^[a-zA-Z0-9_.-]{1,64}$/.test(v.id));
    if(!views.some(v=>v.id===genericView))genericView=views[0]?.id || 'state';
    const data=await view(genericView);if(stamp!==epoch)return;
    const value=v=>esc(typeof v==='string'?v.slice(0,2000):JSON.stringify(v ?? '').slice(0,2000));
    const fields=Array.isArray(data.fields)?data.fields.slice(0,100):[],columns=Array.isArray(data.columns)?data.columns.slice(0,32):[],rows=Array.isArray(data.rows)?data.rows.slice(0,200):[];
    const table=columns.length?`<div class="table-scroll"><table class="materials"><thead><tr>${columns.map(c=>`<th>${value(c.title || c.key)}</th>`).join('')}</tr></thead><tbody>${rows.map(row=>`<tr>${columns.map(c=>`<td>${value(row[c.key])}</td>`).join('')}</tr>`).join('')}</tbody></table></div>`:'';
    const listing=fields.length?`<table class="properties">${fields.map(f=>`<tr><td>${value(f.label || f.key)}</td><td>${value(f.value)}</td></tr>`).join('')}</table>`:'';
    replaceContent(heading(`${esc(currentDevice().name)} · ${esc(currentDevice().location || '')}`)+`<section class="panel"><div class="toolbar"><h2>${esc(data.title || schema.name || currentDevice().name)}</h2>${views.length?`<select id="device-view" aria-label="设备视图">${views.map(v=>`<option value="${esc(v.id)}" ${v.id===genericView?'selected':''}>${esc(v.name || v.id)}</option>`).join('')}</select>`:''}</div>${listing}${table}${!listing&&!table?`<pre class="device-json">${esc(JSON.stringify(data,null,2).slice(0,65536))}</pre>`:''}</section>`);
  }
  function taskMaterialCard(item, task) {
    const stockItem={...item,count:item.stored || '0'}, selected=item.key===materialKey;
    const state=Number(item.active)>0?'active':Number(item.pending)>0?'pending':'completed';
    const stateName={active:'正在加工',pending:'待加工',completed:'已完成'}[state];
    return `<article class="task-material-card ${selected?'active':''}" data-state="${state}" data-node-key="material:${esc(item.key)}">
      <button class="material-select" data-do="material" data-key="${esc(item.key)}" aria-pressed="${selected}" ${presentationTitle(stockItem,'库存数量')} title="${esc(itemTooltip(stockItem,'库存数量'))}">
        <span class="material-card-heading">${icon(stockItem)}<span class="material-card-title"><strong>${presentationName(item)}</strong><span class="material-state">${stateName}</span></span></span>
        <span class="material-card-counts"><span><small>库存</small>${number(item.stored)}</span><span><small>待加工</small>${number(item.pending)}</span><span><small>正在加工</small>${number(item.active)}</span></span>
      </button>
      <div class="material-card-footer"><button class="text-link" data-do="chain" data-key="${esc(item.key)}" data-task="${esc(task.id)}">查看链 →</button></div>
    </article>`;
  }
  async function renderTasks(stamp) {
    let data=await pagedRead('crafting',100,()=>view("tasks",{q:search.crafting,materialQ:search.material,taskFilter,materialFilter,selected:selectedTask,offset:offsets.crafting,limit:100}),stamp);if(stamp!==epoch)return;
    tasks=data.tasks;
    if(!tasks.some(t=>t.id===selectedTask) && tasks.length){selectedTask=tasks[0].id;data=await view("tasks",{q:search.crafting,materialQ:search.material,taskFilter,materialFilter,selected:selectedTask,offset:offsets.crafting,limit:100});if(stamp!==epoch)return;tasks=data.tasks;}
    const task=tasks.find(t=>t.id===selectedTask), materials=task?.materials || [];remember(materials);remember(tasks.map(t=>t.output));
    const percent=task?.total && Number(task.total)>0 ? Math.max(0,Math.min(100,100*(1-Number(task.remaining)/Number(task.total)))) : task?.status==="completed"?100:0;
    if(!materialKey&&materials.length)materialKey=materials[0].key;
    const selectedMaterial=task?(materials.find(i=>i.key===materialKey) || items.get(materialKey)):null;
    let materialChain=null;if(task&&selectedMaterial){try{materialChain=await view('chain',{key:selectedMaterial.key,task:task.id,mode:'actual'});}catch{}if(stamp!==epoch)return;}
    const ended=t=>['completed','cancelled','failed'].includes(t.status);
    const list=group=>group.map(t=>`<button data-node-key="task:${esc(t.id)}" class="task ${t.id===selectedTask?'active':''}" data-do="task" data-id="${esc(t.id)}">${icon(t.output)}<span class="info"><span class="task-cpu">${esc(t.cpuName || t.player || '网页订单')}</span><strong>${presentationName(t.output,'合成任务')} ×${number(t.output?.count)}</strong>${t.matchedMaterial?`<small class="matched-material">命中材料：${esc(t.matchedMaterial)}</small>`:''}</span><span class="task-status">${badge(t.status)}<span>›</span></span></button>`).join('');
    const chainNodes=new Map((materialChain?.nodes || []).map(n=>[n.key,n])),parents=(materialChain?.edges || []).filter(e=>e.to===selectedMaterial?.key);
    const previewNodes=parents.slice(0,2).map(e=>`<span>${icon(chainNodes.get(e.from))}<small>${presentationName(chainNodes.get(e.from),'原材料')}</small><b>× ${number(e.amount)}</b></span>`).join('<b class="recipe-plus">+</b>');
    const materialDetail=selectedMaterial?`<aside class="panel material-inspector">
      <h2>材料检查</h2><div class="inspector-item">${icon(selectedMaterial)}<div><strong>${presentationName(selectedMaterial)}</strong><small>${esc(selectedMaterial.mod || '')}</small></div></div>
      <table class="properties"><tr><td>库存</td><td>${number(selectedMaterial.stored)}</td></tr><tr><td>待加工</td><td>${number(selectedMaterial.pending)}</td></tr><tr><td>正在加工</td><td>${number(selectedMaterial.active)}</td></tr></table>
      <button class="secondary block-full" data-do="recipe" data-key="${esc(selectedMaterial.key)}">查看配方</button><button class="text-link inspector-chain" data-do="chain" data-key="${esc(selectedMaterial.key)}" data-task="${esc(task.id)}">查看完整合成链 →</button>
      <details class="inspector-section" data-inspector-section="recipe" ${openInspectorSections.has('recipe')?'open':''}><summary>配方预览</summary>${parents.length?`<div class="inspector-recipe">${previewNodes}<b class="recipe-plus">→</b><span>${icon(selectedMaterial)}<small>${presentationName(selectedMaterial)}</small></span></div>`:`<p class="small muted">${esc(materialChain?.notice || '本次方案未记录该材料的上游步骤。')}</p>`}</details>
      <details class="inspector-section" data-inspector-section="identity" ${openInspectorSections.has('identity')?'open':''}><summary>物品信息</summary><p class="small muted">${esc(selectedMaterial.registry)}${selectedMaterial.meta==null?'':':'+esc(selectedMaterial.meta)}${selectedMaterial.tagged?' · NBT '+esc(selectedMaterial.variant):''}</p></details>
    </aside>`:`<aside class="panel material-inspector"><h2>材料检查</h2><p class="small muted">选择材料查看详情。</p></aside>`;
    const overview=task?`<section class="panel task-overview">
      <div class="task-overview-line"><div class="task-summary">${icon(task.output)}<div><h2>${presentationName(task.output)} ×${number(task.output?.count)}</h2><div class="task-summary-meta"><span class="muted">${esc(task.cpuName || '网页订单')}</span>${badge(task.status)}${task.merged?' <span class="badge blue">已合并同类订单</span>':''}</div></div></div><div class="task-progress-info"><span>剩余 ${number(task.remaining)} 项</span><strong>${percent.toFixed(1)}%</strong></div></div>
      <div class="progress" role="progressbar" aria-label="工作进度" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${percent.toFixed(1)}"><div style="width:${percent}%"></div></div>
      ${task.status==='unknown'?`<div class="notice">${esc(task.notice || '服务器重启前的任务状态无法自动确认。为避免重复下单，不会自动重试。')}</div>`:''}${task.error?`<div class="notice">${esc(errors[task.error]||task.error)}</div>`:''}
    </section>`:'';
    replaceContent(`<div class="page-heading crafting-heading"><h1>合成进度</h1><button data-do="refresh" aria-label="刷新合成进度">↻ 刷新</button></div>
      <div class="tasks-layout"><section class="panel tasks-panel"><h2>合成任务</h2><div class="toolbar">${searchBox('crafting','搜索任务、产物或描述 · 支持拼音')}</div><div class="task-filter-toolbar"><span>未完成优先</span><div class="tabs">${[['active','进行中'],['all','全部']].map(([v,n])=>`<button data-do="task-filter" data-filter="${v}" class="${taskFilter===v?'selected':''}">${n}</button>`).join('')}</div></div><div class="task-list">${tasks.some(t=>!ended(t))?`<h3 class="task-group-title">进行中的任务（${tasks.filter(t=>!ended(t)).length}）</h3>${list(tasks.filter(t=>!ended(t)))}`:''}${tasks.some(ended)?`<h3 class="task-group-title ended-title">已结束（${tasks.filter(ended).length}）</h3>${list(tasks.filter(ended))}`:''}${tasks.length?'':'<p class="muted">暂无匹配的合成任务</p>'}</div>${pagination(data.total,'crafting',100)}</section>
      <section class="task-main">${task?overview+`<section class="panel task-materials"><div class="material-toolbar"><h2>所需材料 <span class="muted">${number(materials.length)}</span></h2>${searchBox('material','搜索材料名称或描述 · 支持拼音')}</div><div class="material-filter-toolbar"><span>未完成在前</span><div class="tabs">${[['all','全部'],['pending','待加工'],['active','正在加工'],['completed','已完成']].map(([v,n])=>`<button data-do="material-filter" data-filter="${v}" class="${materialFilter===v?'selected':''}">${n}</button>`).join('')}</div></div><div class="material-grid-scroll" tabindex="0" role="region" aria-label="合成材料"><div class="task-material-grid">${materials.map(i=>taskMaterialCard(i,task)).join('') || `<p class="material-grid-empty muted">${search.material || materialFilter!=='all'?'没有匹配的材料，请修改搜索或筛选条件。':'暂无可读取的材料列表'}</p>`}</div></div></section>`:'<div class="panel empty">选择左侧任务查看进度</div>'}</section>${materialDetail}</div>
      ${task?`<div class="task-action-bar"><span title="${esc(task.output?.name)}">${presentationName(task.output)} ×${number(task.output?.count)}</span><div><button data-do="pause" data-id="${esc(task.id)}" data-crafting-id="${esc(task.craftingId)}" ${task.canControl?'':'disabled'}>${task.status==='paused'?'继续任务':'Ⅱ 暂停任务'}</button><button class="danger" data-do="cancel" data-id="${esc(task.id)}" data-crafting-id="${esc(task.craftingId)}" ${task.canControl?'':'disabled'}>取消任务</button></div></div>`:''}`);
  }
  async function renderChain(stamp) {
    await window.webGraphLibraries?.();if(stamp!==epoch)return;
    if(!chain.key){replaceContent(heading()+`<div class="empty"><h2>选择要检查的材料</h2><p>在合成进度中点击材料的“查看链”，或在库存物品详情中打开当前样板关系。</p></div>`);return;}
    const [data,providerData]=await Promise.all([view('chain',{...chain,q:search.chain}),view('interfaces',{limit:80})]);if(stamp!==epoch)return;remember(data.nodes);interfaces=providerData.interfaces;
    const nodes=new Map(data.nodes.map(n=>[n.key,n])),center=nodes.get(chain.key) || items.get(chain.key),visible=new Map([[chain.key,0]]);
    for(const direction of [-1,1]){let frontier=[chain.key];for(let depth=1;depth<=(direction<0?chainDepth.up:chainDepth.down);depth++){const next=[];for(const edge of data.edges){const from=direction<0?edge.to:edge.from,to=direction<0?edge.from:edge.to;if(frontier.includes(from)&&!visible.has(to)&&nodes.has(to)){visible.set(to,direction*depth);next.push(to);}}frontier=next;if(visible.size>48)break;}}
    if(center)nodes.set(chain.key,center);
    const sources=new Map(),sourceCounts=new Map();for(const p of interfaces)for(const slot of p.slots)if(slot.item){if(!sources.has(slot.item.key))sources.set(slot.item.key,{provider:p,slot:slot.slot});sourceCounts.set(slot.item.key,(sourceCounts.get(slot.item.key)||0)+1);}
    const edges=data.edges.filter(e=>e.from!==e.to&&visible.has(e.from)&&visible.has(e.to));
    const graphNodes=[...visible.keys()].filter(key=>nodes.has(key)).map(key=>{const i=nodes.get(key);return `<button class="graph-node ${key===chain.key?'active':''} ${search.chain&&!i.matches?'search-dim':''}" data-do="recenter" data-key="${esc(key)}" title="${esc(i.name)} · ${esc(i.registry)}:${esc(i.meta)}">${icon(i)}<strong>${presentationName(i)}</strong><span>× ${number(i.count)}</span><em>● ${chain.mode==='actual'?'方案材料':'当前样板'}</em></button>`;}).join('');
    const layoutKey=JSON.stringify({center:chain.key,nodes:[...visible.keys()],edges,search:search.chain,mode:chain.mode});
    const steps=edges.filter(e=>e.from===chain.key || e.to===chain.key),incoming=steps.filter(e=>e.to===chain.key),sourcePattern=incoming[0]?.pattern,firstSource=sources.get(sourcePattern);
    const inputs=incoming.map(e=>{const item=nodes.get(e.from);return `<button class="chain-input-row" data-do="recenter" data-key="${esc(e.from)}">${icon(item)}<span><strong>${presentationName(item,'原材料')} × ${number(e.amount)}</strong><small>${esc(item?.registry)}<br>Meta: ${esc(item?.meta)}</small></span></button>`;}).join('');
    const inspector=center?`<aside class="panel chain-detail"><h2>${presentationName(center)}</h2><div class="detail-item">${icon(center)}<div><strong>${presentationName(center)}</strong><small>注册名<br>${esc(center.registry)}<br>元数据 ${esc(center.meta)}</small></div></div><table class="properties"><tr><td>当前样板位置</td><td>${firstSource?esc(firstSource.provider.name)+' / 槽位 '+(firstSource.slot+1)+((sourceCounts.get(sourcePattern)||0)>1?' 等 '+sourceCounts.get(sourcePattern)+' 处':''):'未找到对应接口'}</td></tr><tr><td>${chain.mode==='actual'&&data.mode!=='remaining'?'计划数量':'样板单次用量'}</td><td>${number(center.count)}</td></tr><tr><td>查看模式</td><td>${chain.mode==='actual'?(data.mode==='remaining'?'CPU 剩余任务样板':'本次任务实际方案'):'当前可用样板'}</td></tr></table><h3>输入材料${chain.mode==='actual'&&data.mode!=='remaining'?'（本任务）':'（单次）'}</h3><div class="chain-inputs">${inputs || '<p class="muted small">没有已记录的上游步骤。</p>'}</div><button class="secondary block-full" data-do="recipe" data-key="${esc(center.key)}">查看工作台 / 机器配方</button><button class="secondary block-full" data-do="locate-pattern" data-pattern="${esc(sourcePattern || '')}" ${firstSource?'':'disabled'}>定位接口样板</button></aside>`:'';
    replaceContent(`<div class="chain-breadcrumb"><button data-do="back-tasks">合成进度</button> / ${esc(tasks.find(t=>t.id===chain.task)?.output?.name || '网络库存')} / <strong>${presentationName(center,'材料')}</strong></div><div class="chain-page-heading"><h1>合成链</h1><div class="tabs"><button data-do="chain-mode" data-mode="actual" class="${chain.mode==='actual'?'selected':''}" ${chain.task?'':'disabled'}>本次任务实际方案</button><button data-do="chain-mode" data-mode="patterns" class="${chain.mode==='patterns'?'selected':''}">当前可用样板</button></div><span class="readonly-badge">只读</span><button data-do="back-tasks">← 返回合成进度</button></div><div class="layout chain-layout"><section class="panel chain-panel"><div class="chain-toolbar"><div class="search-field">${searchBox('chain','搜索名称或描述 · 支持拼音…')}</div><button data-do="expand-chain" data-direction="up" ${chainDepth.up>=2?'disabled':''}>↑ 展开上游</button><button data-do="expand-chain" data-direction="down" ${chainDepth.down>=2?'disabled':''}>↓ 展开下游</button><button data-do="center-chain">⌖ 居中选中项</button></div>${data.notice?`<div class="notice info">${esc(data.notice)}</div>`:''}<div class="chain-legend"><span>原材料</span><span>选中材料</span><span>产品</span></div><div class="chain-graph"><div id="chain-viewport" class="chain-viewport" data-layout="${esc(layoutKey)}" aria-label="合成链画布，按住鼠标左键拖动，滚轮缩放"><div class="chain-stage"><svg class="chain-lines" aria-hidden="true"><defs><marker id="chain-arrow" markerWidth="7" markerHeight="7" refX="6" refY="3.5" orient="auto"><path d="M0 0 L7 3.5 L0 7Z"/></marker></defs><g class="chain-edge-paths"></g></svg>${graphNodes}</div></div><div class="chain-map-controls"><button data-do="chain-zoom-in" aria-label="放大合成链">＋</button><button data-do="chain-zoom-out" aria-label="缩小合成链">−</button><span id="chain-scale">100%</span><button data-do="chain-fit">查看全图</button></div></div><div class="chain-footnote"><span>左键拖动画布 · 滚轮缩放 · 点击材料查看上下游</span><span>替代材料以本次实际方案为准。</span></div></section>${inspector}</div>`);
      window.webChainGraph.mount($('chain-viewport'),edges,chain.key);
  }
  function recipeSlot(item) {
    return `<button class="recipe-slot" ${item?`data-do="recipe" data-key="${esc(item.key)}" title="${esc(item.name)} · 数量 ${esc(window.webNumbers.full(item.count))}${item.consumed===false?' · 不消耗':''}" aria-label="${esc(item.name)} × ${esc(item.count)}"`:'disabled aria-label="空槽位"'}>${item?icon(item)+`<span class="recipe-count">${number(item.count)}</span>${item.consumed===false?'<span class="recipe-catalyst">♻</span>':''}`:''}${item?.chance<10000?`<span class="recipe-chance">${(item.chance/100).toFixed(1)}%</span>`:''}</button>`;
  }
  function recipeCard(recipe) {
    remember(recipe.outputs);remember(recipe.fluidInputs);remember(recipe.fluidOutputs);recipe.inputs.forEach(i=>remember(i.choices));
    const crafting=['crafting','arcane'].includes(recipe.kind), columns=crafting?3:4, input=[];
    if(crafting && recipe.width>0) {
      for(let row=0;row<3;row++)for(let col=0;col<3;col++)input.push(col<recipe.width?recipe.inputs[row*recipe.width+col]?.choices[0]:null);
    } else recipe.inputs.forEach(i=>input.push(i.choices[0]));
    while(input.length<(crafting?9:(input.length?Math.max(4,Math.ceil(input.length/4)*4):0)))input.push(null);
    const fluids=list=>(list||[]).map(f=>`<button class="recipe-fluid" data-do="recipe" data-key="${esc(f.key)}" title="${esc(f.name)} · ${esc(window.webNumbers.full(f.amount))} mB${f.chance<10000?' · 概率 '+(f.chance/100).toFixed(1)+'%':''}"><div class="fluid-tank" style="--fluid-color:${f.color?'#'+Number(f.color).toString(16).padStart(6,'0').slice(-6):'#73a6b6'}"><b>${number(f.amount)}<small>mB</small></b></div><span>${presentationName(f)}</span></button>`).join('');
    const state=autoPatterns.get(device+':'+recipe.id), enabled=!!recipe.id && recipe.autoPattern!==false && currentDevice()?.type==='factoryautomation:ae' && currentDevice()?.canEdit;
    const reason=!recipe.id || recipe.autoPattern===false?'此配方类型暂不支持自动创建样板':currentDevice()?.type!=='factoryautomation:ae'?'先选择 ME 网络':!currentDevice()?.canEdit?'需要 AE 网络建造权限':'';
    const multiplier=autoPatternMultipliers.get(device+':'+recipe.id) ?? '1';
    const multiplierEnabled=enabled && !state?.pending && recipe.kind==='machine';
    const multiplierTitle=recipe.kind==='machine'?'原料与全部产物同步乘以此倍数':'原生工作台与奥术配方固定为 1 倍';
    const autoButton=`<div class="recipe-auto-actions"><div class="recipe-auto-controls"><button class="primary" data-do="auto-pattern" data-recipe-id="${esc(recipe.id || '')}" ${!enabled || state?.pending?'disabled':''} title="${esc(reason)}">${state?.pending?'正在匹配机器…':'自动创建样板'}</button><label class="recipe-auto-amount" title="${esc(multiplierTitle)}"><span>倍数</span><input class="auto-pattern-multiplier" data-recipe-id="${esc(recipe.id || '')}" type="text" inputmode="numeric" pattern="[0-9]+" maxlength="19" value="${esc(multiplier)}" aria-label="样板倍数" ${!multiplierEnabled?'disabled':''}></label></div><p class="${state?.error?'recipe-auto-error':'muted'} small" role="status">${esc(state?.message || reason || (recipe.kind==='arcane'?'写入奥术装配室的知识核心':'消耗 1 个空白样板，自动放入合适接口；槽位满时按需从 ME 网络安装样板容量卡'))}</p></div>`;
    return `<article class="recipe-card" ${recipe.id?`data-node-key="recipe:${esc(recipe.id)}"`:''}><h3 class="recipe-machine">${recipe.machineDisplay?icon(recipe.machineDisplay)+presentationName(recipe.machineDisplay):esc(recipe.machine)}</h3><div class="recipe-diagram"><div class="recipe-inputs">${input.length?`<div class="recipe-item-grid" style="--columns:${columns}">${input.map(recipeSlot).join('')}</div>`:''}${recipe.fluidInputs?.length?`<div class="recipe-fluids">${fluids(recipe.fluidInputs)}</div>`:''}</div><span class="recipe-arrow" aria-hidden="true">→</span><div class="recipe-products">${recipe.outputs.length?`<div class="recipe-item-grid" style="--columns:${Math.min(4,Math.max(1,recipe.outputs.length))}">${recipe.outputs.map(recipeSlot).join('')}</div>`:''}${recipe.fluidOutputs?.length?`<div class="recipe-fluids">${fluids(recipe.fluidOutputs)}</div>`:''}</div>${autoButton}</div>${recipeMode==='recipes' && recipe.id?`<button class="secondary recipe-route-action" data-do="recipe-route" data-recipe-id="${esc(recipe.id)}">以此规划线路</button>`:''}<div class="recipe-metadata">${recipe.durationTicks?`<span>总耗电 <b>${number(BigInt(recipe.eut||0)*BigInt(recipe.durationTicks))} EU</b></span><span>使用 <b>${number(recipe.eut)} EU/t</b></span><span>时间 <b>${number(Number(recipe.durationTicks)/20)} 秒</b></span>`:`<span>${crafting?(recipe.kind==='arcane'?'奥术工作台':'工作台')+' · 将鼠标放到槽位上查看物品名称':'熔炉'}</span>`}${recipe.special?`<span>特殊参数 ${esc(recipe.special)}</span>`:''}</div>${recipe.inputs.some(i=>i.choices.length>1)?'<p class="muted small">矿辞槽位显示第一种候选；点击物品查看详细配方。</p>':''}</article>`;
  }
  async function renderRecipes(stamp) {
    if(!recipeItem){
      let data=await api("catalog/items",{q:search.recipes,page:recipePage,limit:60,type:"all",grouped:true,view:"recipes"});if(stamp!==epoch)return;
      const last=Math.max(0,Math.ceil(data.total/60)-1);
      if(recipePage>last){recipePage=last;data=await api("catalog/items",{q:search.recipes,page:recipePage,limit:60,type:"all",grouped:true,view:"recipes"});if(stamp!==epoch)return;}
      remember(data.items);
      const catalog=await window.webCatalogGroups.render('recipes',data,{api,q:search.recipes,filters:{view:"recipes"},limit:60,esc,icon,grid:true,item:i=>itemCard(i,"recipe"),remember,refresh:render,current:()=>stamp===epoch && page==='recipes' && !recipeItem && !!session?.authenticated});
      if(stamp!==epoch)return;
      replaceContent(heading("工作台、奥术工作台、熔炉和 GT 机器配方")+`<section class="panel" id="recipe-results"><div class="toolbar">${searchBox("recipes","搜索物品或流体、拼音或注册名…")}</div>${recipePagination(data,60,'-top')}<div class="inventory">${catalog || '<div class="empty">暂未索引到匹配物品或流体</div>'}</div>${recipePagination(data,60,'-bottom')}</section>`);return;
    }
    const load=()=>api("catalog/recipes",{item:items.get(recipeItem)?.fluid?(items.get(recipeItem).presentationKey || recipeItem):recipeItem,q:search.recipes,output:search.recipeOutput,input:search.recipeInput,page:recipePage,mode:recipeMode});
    let data=await load();if(stamp!==epoch)return;
    const last=Math.max(0,Math.ceil(data.total/12)-1);
    if(recipePage>last){recipePage=last;data=await load();if(stamp!==epoch)return;}
    recipeData=data;
    const modes=`<div class="tabs" role="group" aria-label="配方查询方向"><button data-do="recipe-mode" data-mode="recipes" class="${recipeMode==='recipes'?'selected':''}" aria-pressed="${recipeMode==='recipes'}">产出配方</button><button data-do="recipe-mode" data-mode="uses" class="${recipeMode==='uses'?'selected':''}" aria-pressed="${recipeMode==='uses'}">材料用途</button></div>`;
    const filters=`<div class="recipe-search-fields"><label for="search-recipes">机器${searchBox('recipes','搜索机器或拼音…')}</label><label for="search-recipeOutput">产物${searchBox('recipeOutput','搜索产物、流体或拼音…')}</label><label for="search-recipeInput">原材料${searchBox('recipeInput','搜索原材料、流体或拼音…')}</label></div><p class="muted small recipe-search-hint">多个条件同时满足；支持中文、拼音、注册名及物品描述。</p>`;
    const item=items.get(recipeItem);replaceContent(heading("读取服务端已注册的配方；特殊 NEI 页面暂不支持")+`<div class="layout recipe-layout"><section id="recipe-results"><div class="toolbar"><button data-do="recipe-clear">← 所有物品</button>${modes}</div>${filters}${recipePagination(data,12,'-top')}${data.recipes.map(recipe=>recipeCard(recipe)).join("") || '<div class="empty">暂无匹配的配方；可清除搜索条件重试，或等待配方索引完成。</div>'}${recipePagination(data,12,'-bottom')}</section>${details(item,"recipe")}</div>`);
  }
  async function renderEditor(stamp) {
    const expanded=page==="expanded";
    if(!editor || editor.expanded!==expanded){const capabilities=await view("pattern");if(stamp!==epoch)return;editor={expanded,crafting:!expanded,inputs:[],outputs:[],substitute:false,beSubstitute:true,inverted:false,page:0,interface:"",slot:0,expectedKey:"",capabilities};offsets.picker=0;selection={side:'inputs',index:0};}
    if(pendingPattern){const draft=await view("pattern",pendingPattern);if(stamp!==epoch)return;remember(draft.inputs);remember(draft.outputs);Object.assign(editor,draft);pendingPattern=null;}
    const pickerSize=pickerSizes[page];
    const [catalog, providers]=await Promise.all([pagedRead('picker',pickerSize,()=>api("catalog/items",{q:search.picker,page:Math.floor(offsets.picker/pickerSize),limit:pickerSize}),stamp),view("interfaces",{limit:80})]);if(stamp!==epoch)return;
    remember(catalog.items);interfaces=providers.interfaces;
    const visible=expanded?16:9, inCount=expanded?(editor.inverted?8:32):9,outCount=expanded?(editor.inverted?32:8):(editor.crafting?1:3),start=expanded?editor.page*16:0;
    const grid=(side,count)=>{const at=expanded && count>16?start:0;return Array.from({length:Math.min(count-at,visible)},(_,n)=>{const i=at+n,item=editor[side][i];return slot(item,`data-do="select-slot" data-side="${side}" data-index="${i}" aria-label="${side==='inputs'?'输入':'输出'}槽 ${i+1}：${esc(item?.name || '空槽')}"`,selection.side===side&&selection.index===i);}).join("");};
    const source=interfaces.find(i=>i.id===editor.interface),chosen=editor[selection.side][selection.index];
    const outputItems=editor.crafting?(editor.preview?[editor.preview]:editor.outputs.filter(Boolean)):editor.outputs.filter(Boolean);
    const previewList=(list)=>list.filter(Boolean).map(i=>`<div class="preview-row">${icon(i)}<span>${presentationName(i)}</span><b>× ${number(i.count)}</b></div>`).join('') || '<p class="muted small">尚未设置</p>';
    const modeTools=!expanded?`<div class="tabs pattern-mode"><button data-do="pattern-mode" data-mode="crafting" class="${editor.crafting?'selected':''}">工作台样板</button><button data-do="pattern-mode" data-mode="processing" class="${!editor.crafting?'selected':''}">加工样板</button></div>`:`<div class="expanded-mode"><span>模式：加工样板</span><button data-do="invert">${editor.inverted?'8 输入 / 32 输出':'32 输入 / 8 输出'} ⇄</button></div>`;
    replaceContent((expanded?heading('').replace('<button data-do="refresh">',modeTools+'<button data-do="refresh">'):heading('')+modeTools)+`<div class="layout editor-layout ${expanded?'expanded-layout':''}"><section class="editor-main"><section class="panel editor-panel ${editor.crafting?'workbench-editor':'processing-editor'}"><h2 class="panel-title">${expanded?'配方编辑 · 多输入加工':'配方编辑（3×3）'}</h2><div class="pattern-area"><div class="input-grid-wrap"><h3>${expanded?'原材料':''}</h3>${expanded?`${window.webPagination.render({key:'pattern-slots',total:2,page:editor.page,className:'pattern-paging',compact:true,current:()=>page==='expanded' && !!session?.authenticated,change:async target=>{editor.page=target;selection={side:editor.inverted?'outputs':'inputs',index:target*16};await render();}})}`:''}<div class="pattern-grid ${expanded?'expanded':''}">${grid('inputs',inCount)}</div></div><span class="arrow">➜</span><div class="output-grid-wrap"><h3>${expanded?'产品':''}</h3><div class="pattern-grid outputs ${expanded&&outCount>16?'wide':''}">${editor.crafting?slot(editor.preview || outputItems[0]):grid('outputs',outCount)}</div></div></div><div class="pattern-tools"><label><input id="substitute" type="checkbox" ${editor.substitute?'checked':''}>允许替代材料</label>${!editor.crafting?`<label><input id="be-substitute" type="checkbox" ${editor.beSubstitute?'checked':''}>允许被替代</label>`:''}<div class="draft-buttons"><button class="secondary" data-do="clear-draft">清空</button>${editor.crafting?'<button class="primary" data-do="pattern-preview">验证配方</button>':''}</div></div><div class="slot-edit-toolbar"><span>选中${selection.side==='inputs'?'输入':'输出'}槽 ${selection.index+1}：${esc(chosen?.name || '空槽')}</span><input id="slot-count" type="number" min="1" max="2147483647" value="${esc(chosen?.count || 1)}" aria-label="当前槽位数量" ${editor.crafting?'disabled':''}><button data-do="remove-slot">移除</button></div><p class="draft-note">网页槽位用于编辑配方，不从网络取出物品。</p></section><section class="panel picker"><h2>搜索并选择材料</h2><div class="toolbar"><div class="search-field">${searchBox('picker','搜索物品名称或描述 · 支持拼音…')}</div></div><div class="inventory">${catalog.items.map(i=>itemCard(i,'pick')).join('')}</div>${pagination(catalog.total,'picker',pickerSize)}</section></section><aside class="editor-sidebar"><section class="panel encoding-panel"><h2 class="panel-title">${expanded?'编码预览':'编码与写入'}</h2>${expanded?'<div class="encoding-mode">模式 <strong>加工样板</strong></div>':''}<div class="blank-pattern"><span>网络可用</span>${editor.capabilities.blankPattern?`<div>${icon(editor.capabilities.blankPattern)}<strong>空白样板</strong><b>${number(editor.capabilities.blankPattern.count)}</b></div>`:'<span class="muted">提交时由 AE 检查</span>'}</div><h3>写入目标</h3><div class="write-target"><label for="write-interface">接口</label><select id="write-interface"><option value="">选择接口</option>${interfaces.map(i=>`<option value="${esc(i.id)}" ${i.id===editor.interface?'selected':''}>${esc(i.name)} · ${esc(i.location)}</option>`).join('')}</select><label for="write-slot">槽位</label><select id="write-slot">${source?source.slots.map(s=>`<option value="${s.slot}" ${s.slot===editor.slot?'selected':''}>${s.slot+1}${s.item?' · 已占用':''}</option>`).join(''):'<option>—</option>'}</select></div><label class="overwrite-check"><input id="overwrite" type="checkbox">确认覆盖已有样板</label><div class="notice">空槽消耗一个空白样板；覆盖已有样板前需要确认。</div>${[...editor.inputs,...editor.outputs].some(i=>i?.fluid || i?.resourceType)?'<div class="notice">含流体或其他资源的样板当前只读，请在游戏内终端编辑。</div>':''}<button class="primary block-full" data-do="encode" ${!editor.interface || !currentDevice()?.canEdit || [...editor.inputs,...editor.outputs].some(i=>i?.fluid || i?.resourceType)?'disabled':''}>⇧ 编码样板</button><button class="secondary block-full" data-do="reload-pattern" ${!editor.interface?'disabled':''}>⇩ 从接口载入</button></section><section class="panel pattern-preview"><h2 class="panel-title">样板预览</h2><div class="preview-columns"><section><h3>输入（${editor.inputs.filter(Boolean).length}）</h3>${previewList(editor.inputs)}</section><section><h3>输出（${outputItems.length}）</h3>${previewList(outputItems)}</section></div></section></aside></div>`);
  }
  function planMaterialCard(item) {
    const positive=value=>value!=null && BigInt(value)>0, unit=item.fluid?' <small>mB</small>':'';
    const shortage=positive(item.missingAmount), lines=[];
    const metric=(key,label,value,style='')=>lines.push(`<div data-plan-metric="${key}" class="${style}"><dt>${label}</dt><dd>${number(value)}${unit}</dd></div>`);
    if(positive(item.stored))metric('stored','可用数量',item.stored);
    if(shortage)metric('missing','缺少数量',item.missingAmount,'plan-shortage-amount');
    if(positive(item.craft)){
      metric('craft','合成数量',item.craft);
      if(positive(item.craftRounds))lines.push(`<div data-plan-metric="rounds"><dt>轮数</dt><dd>${number(item.craftRounds)}</dd></div>`);
    }else if(!shortage && positive(item.stored) && item.usedPercent!=null){
      const percent=Number(item.usedPercent), format=digits=>percent>0 && percent<10**-digits?'<' +(10**-digits).toFixed(digits)+'%':percent.toFixed(digits).replace(/\.?0+$/,'')+'%';
      if(Number.isFinite(percent) && percent>0)lines.push(`<div data-plan-metric="percent" class="plan-usage"><dt>使用</dt><dd><span title="${esc(format(4)+(item.available!=null?' · 初始库存：'+window.webNumbers.full(item.available)+(item.fluid?' mB':''):''))}">${esc(format(2))}</span></dd></div>`);
    }
    if(item.stored==null && positive(item.required)){
      metric('required','库存需求',item.required);
      lines.push('<div class="muted"><dt>可用数量</dt><dd>未知</dd></div>');
    }
    const displayed={...item,count:positive(item.craft)?item.craft:item.required ?? item.stored ?? item.count};
    return `<article class="plan-material-card ${shortage?'plan-missing-card':''}" data-node-key="plan:${esc(item.key)}"><header><h4 title="${esc(item.name)}">${presentationName(item)}</h4>${shortage?'<b class="plan-missing-label">缺料</b>':''}</header><div class="plan-material-main"><dl>${lines.join('') || '<div class="muted"><dd>未提供材料用量</dd></div>'}</dl>${icon(displayed)}</div><div class="plan-material-actions">${shortage?`<button class="text-link" data-do="plan-recipe" data-key="${esc(item.key)}">查看配方</button>`:''}<button class="text-link" data-do="plan-chain" data-key="${esc(item.key)}">查看链 →</button></div></article>`;
  }
  function renderPlan() {
    const data=planView;if(!data)return;
    const root=$('modal-body'), target=root.cloneNode(false);
    const materials=[...(data.materials || [])].sort((a,b)=>Number(BigInt(b.missingAmount || 0)>0)-Number(BigInt(a.missingAmount || 0)>0));
    const missing=materials.filter(i=>BigInt(i.missingAmount || 0)>0), rows=planMissingOnly?missing:materials;
    const missingTypes=data.missingTypes ?? missing.length, known=data.missingKnown ?? materials.every(i=>i.missingAmount!=null);
    const eligibleCpus=data.cpus.filter(c=>c.eligible ?? (!c.busy&&c.playerAllowed&&BigInt(c.bytes)>=BigInt(data.bytes))).sort((a,b)=>Number(!!b.mergeable)-Number(!!a.mergeable));
    const shortageNotice=missingTypes>0?`<div class="plan-shortage-notice" role="status"><strong>缺少 ${number(missingTypes)} 种材料，无法下单</strong><span>下方列出缺少的材料与数量；补齐后重新预览合成。</span></div>`:data.simulation?`<div class="notice">${known?'AE 返回模拟方案，无法提交；未发现可列出的缺料，请检查下方计算错误或合成链。':'当前服务器尚未提供缺料数量，请更新 AE 网页方块 mod 后重新预览。'}</div>`:'';
    target.innerHTML=`<div class="task-summary">${icon(data.output)}<div><h2>${presentationName(data.output)} ×${number(data.output.count)}</h2><span class="muted"><span title="${esc(window.webNumbers.full(data.bytes))} B">需要 ${bytes(data.bytes)} 的合成 CPU</span></span></div></div>${shortageNotice}${data.error?`<div class="notice">${esc(data.error)}</div>`:''}<section class="plan-controls"><label for="plan-cpu">选择合成 CPU</label><select id="plan-cpu" class="wide-search" ${eligibleCpus.length?'':'disabled'}>${eligibleCpus.map(c=>`<option value="${esc(c.id)}" data-crafting-id="${esc(c.craftingId || '')}" data-merge="${!!c.mergeable}" title="容量 ${esc(window.webNumbers.full(c.bytes))} B · 已用 ${esc(window.webNumbers.full(c.usedBytes || 0))} B · ${esc(window.webNumbers.full(c.coprocessors))} 协处理器">${esc(c.name)} · ${c.mergeable?'合并同类订单 · ':''}${bytes(c.bytes)} · ${esc(window.webNumbers.quantity(c.coprocessors))} 协处理器</option>`).join('')}</select>${!eligibleCpus.length&&!data.error&&!data.simulation?'<div class="notice">没有可用的玩家合成 CPU，请等待空闲 CPU，或增加合成存储容量。</div>':''}<button class="primary block-full" data-do="submit-plan" ${data.simulation||data.error||missingTypes>0||!eligibleCpus.length?'disabled':''}>${eligibleCpus[0]?.mergeable?'确认合并下单':'确认下单'}</button><p id="plan-merge-status" class="muted small">${eligibleCpus[0]?.mergeable?'本次数量将追加到所选 CPU 的同类订单；暂停和取消将作用于合并后的整个任务。':'提交时会再次检查库存、网络和权限。产物保留在 ME 网络。'}</p></section><section class="plan-materials"><div class="plan-material-toolbar"><h3>${planMissingOnly?'缺料清单':'合成材料'}</h3><div class="tabs"><button data-do="plan-filter" data-filter="missing" class="${planMissingOnly?'selected':''}" ${!missingTypes?'disabled':''}>只看缺料（${number(missingTypes)}）</button><button data-do="plan-filter" data-filter="all" class="${!planMissingOnly?'selected':''}">全部材料（${number(data.materialTypes ?? materials.length)}）</button></div></div><div class="plan-search"><label class="sr-only" for="plan-search">搜索合成材料</label><input id="plan-search" type="search" class="wide-search" value="${esc(planQuery)}" placeholder="搜索材料名称或描述 · 支持拼音…" maxlength="200"><button data-do="plan-search-clear" ${planQuery?'':'disabled'}>清空</button></div><p id="plan-search-status" class="muted small" role="status">${planSearching?'正在搜索…':`显示 ${number(rows.length)} / ${number(planMissingOnly&&!planQuery?missingTypes:(data.matchedMaterialTypes ?? rows.length))} 种${planMissingOnly?'缺料':'材料'}${planQuery?' · 搜索整个合成计划':''}`}</p><p class="muted small">可用数量为本次计划的库存取料；使用为其占初始库存的比例。合成数量和轮数仅在需要合成时显示。</p>${data.truncated&&(!planMissingOnly||data.missingTruncated)?`<div class="notice">${planQuery?'匹配材料':'材料列表'}较长，仅展示前 ${number(rows.length)} 项，缺料优先。${data.missingTruncated?'缺料清单也未完整显示，请同时在游戏内查看。':''}</div>`:''}<div class="plan-material-grid">${rows.map(planMaterialCard).join('') || `<p class="plan-grid-empty muted">${planQuery?(planMissingOnly?'没有匹配的缺料，请修改搜索词或切换全部材料。':'没有匹配的材料，请修改搜索词。'):'没有可显示的材料'}</p>`}</div></section>`;
    const current=root.querySelector('.plan-materials');
    if(current) morphdom(current,target.querySelector('.plan-materials'),{getNodeKey:node=>node.id || node.dataset?.nodeKey,onBeforeElUpdated:(from,to)=>{if(from===document.activeElement&&from.id==='plan-search'){to.value=from.value;to.setAttribute('value',from.value);}return !from.isEqualNode(to);}});
    else root.replaceChildren(...target.childNodes);
    root.querySelector('.plan-materials').setAttribute('aria-busy',String(planSearching));
    window.webPresentations.scan();
  }
  async function searchPlanMaterials(stamp) {
    const id=planId, query=planQuery, missingOnly=planMissingOnly;
    if(!id || !$('modal').open || stamp!==planSearchEpoch)return;
    try {
      const data=await view('plan',{id,q:query,filter:missingOnly?'missing':'all'});
      if(stamp!==planSearchEpoch || id!==planId || !$('modal').open)return;
      remember(data.materials);remember([data.output]);planView=data;planSearching=false;renderPlan();
    } catch(error) {
      if(stamp!==planSearchEpoch || id!==planId || !$('modal').open)return;
      planSearching=false;renderPlan();$('plan-search-status').textContent='搜索失败：'+error.message;reportError(error);
    }
  }
  function schedulePlanSearch(delay=250) {
    clearTimeout(planSearchTimer);const stamp=++planSearchEpoch;planSearching=true;
    if($('plan-search-status'))$('plan-search-status').textContent='正在搜索…';
    const clear=$('modal-body').querySelector('[data-do="plan-search-clear"]');if(clear)clear.disabled=!planQuery;
    $('modal-body').querySelector('.plan-materials')?.setAttribute('aria-busy','true');
    planSearchTimer=setTimeout(()=>searchPlanMaterials(stamp),delay);
  }
  async function preview(key) {
    const amount=Number($('craft-amount')?.value || 1);if(!Number.isSafeInteger(amount)||amount<1||amount>1000000000)throw new Error("数量需为 1～10亿的整数。");
    $('modal-title').textContent="合成预览";$('modal-body').innerHTML='<div class="loading">AE 正在计算合成计划…</div>';$('modal').showModal();requestId=crypto.randomUUID();planId="";planView=null;planQuery="";planSearching=false;clearTimeout(planSearchTimer);planSearchEpoch++;
    const initial=await action("plan",{key,amount});planId=initial.id;
    for(let tries=0;tries<150 && $('modal').open && planId===initial.id;tries++) {
      const data=await view("plan",{id:initial.id});if(data.status!=="ready"){await new Promise(resolve=>setTimeout(resolve,1000));continue;}
      remember(data.materials);remember([data.output]);
      planView=data;planMissingOnly=data.materials.some(i=>BigInt(i.missingAmount || 0)>0);renderPlan();return;
    }
    if($('modal').open)$('modal-body').textContent="计算尚未完成，可关闭后稍后重新尝试。";
  }
  function navigate(next) {if(currentDevice() && currentDevice().type!=='factoryautomation:ae' && !['device','recipes','routes','machines'].includes(next))next='device';if(next===page)return;page=next;invalidateReads();location.hash=next;const saved=pageSnapshots.get(snapshotKey());if(saved)replaceContent(saved);else{$('content').replaceChildren();$('content').textContent='正在读取…';renderedPage='';}document.querySelectorAll('[data-page]').forEach(el=>el.classList.toggle('active',el.dataset.page===page));if(!busy)render();}
  document.addEventListener('click',async event=>{
    const button=event.target.closest('[data-do]');if(!button||button.disabled||button.closest('[data-pagination]'))return;const command=button.dataset.do;
    try {
      switch(command) {
        case 'close':$('modal').close();planId="";return;
        case 'requester-edit': {
          if(!canManageRequesters())return;const r=requesters.find(r=>r.id===button.dataset.requester),s=r?.slots.find(s=>s.slot===Number(button.dataset.slot));if(!s)return;
          requesterDraft={...s,device,requester:r.id,name:r.name,originalItem:s.item,quantity:s.quantity || '0',batch:s.batch || '0'};showRequesterDraft();return;
        }
        case 'requester-pick':if(requesterDraft && !requesterSaving){requesterDraft.item=items.get(button.dataset.key);showRequesterDraft();}return;
        case 'requester-save':await saveRequester('save');return;
        case 'requester-clear':await saveRequester('clear');return;
        case 'refresh':responses.clear();await directory();if(page==='inventory')await window.webInventory?.refresh(device,inventoryFetch(device));await render();return;
        case 'machine':selectedMachine=button.dataset.id;await render();if(matchMedia('(max-width:1100px)').matches)document.querySelector('.machine-inspector')?.scrollIntoView({behavior:'smooth',block:'start'});return;
        case 'machine-filter':machineFilter=button.dataset.filter;offsets.machines=0;await render();return;
        case 'amount':$('craft-amount').value=String(Math.min(1000000000,Math.max(1,Number($('craft-amount').value || 1)+Number(button.dataset.delta))));amounts.set(selectedItem,$('craft-amount').value);return;
        case 'directory':await directory();await render();return;
        case 'item':selectedItem=button.dataset.key;await render();return;
        case 'filter':inventoryFilter=button.dataset.filter;offsets.inventory=0;await render();return;
        case 'plan-recipe':if($('modal').open)$('modal').close();
        case 'recipe':recipeItem=button.dataset.key;recipePage=0;recipeMode="recipes";search.recipes="";search.recipeOutput="";search.recipeInput="";navigate('recipes');await render();return;
        case 'recipe-route': {
          const recipe=recipeData?.recipes.find(row=>row.id===button.dataset.recipeId),item=items.get(recipeItem);
          if(!recipe || !item)return;
          window.webRecipePlanner.start(item,recipe);navigate('routes');await render();return;
        }
        case 'auto-pattern':{
          const recipe=button.dataset.recipeId, target=device, key=target+':'+recipe;
          if(autoPatterns.get(key)?.pending || !currentDevice()?.canEdit)return;
          const control=button.closest('.recipe-auto-actions').querySelector('.auto-pattern-multiplier'),multiplier=control.value.trim();
          if(!/^[1-9][0-9]{0,18}$/.test(multiplier)){toast(errors.invalid_pattern_multiplier);return;}
          if(BigInt(multiplier)>9223372036854775807n){toast(errors.pattern_amount_overflow);return;}
          const input={recipe,...(!control.disabled?{multiplier}:{})};
          autoPatternMultipliers.set(key,multiplier);control.disabled=true;
          autoPatterns.set(key,{pending:true,message:'正在匹配机器与不消耗材料…'});button.disabled=true;
          button.textContent='正在匹配机器…';
          try{
            const result=await api(`devices/${target}/actions/recipe-encode`,input,true);
            const message=(result.existing?'已存在，未重复创建':result.arcane?'已写入知识核心':'已创建并放入接口')+(result.capacityCards?` · 自动安装 ${window.webNumbers.quantity(result.capacityCards)} 张样板容量卡`:'')+` · 维度 ${result.dimension} · ${result.location}`+(result.arcane?'':` · 槽位 ${result.slot+1}`);
            autoPatterns.set(key,{message});toast(message);
          }catch(error){autoPatterns.set(key,{error:true,message:error.message});reportError(error);}
          if(page==='recipes' && device===target)await render();return;
        }
        case 'recipe-clear':recipeItem="";search.recipes="";search.recipeOutput="";search.recipeInput="";recipePage=0;await render();return;
        case 'recipe-mode':recipeMode=button.dataset.mode;recipePage=0;await render();return;
        case 'preview':await preview(button.dataset.key);return;
        case 'plan-filter':planMissingOnly=button.dataset.filter==='missing';schedulePlanSearch(0);return;
        case 'plan-search-clear':planQuery='';$('plan-search').value='';$('plan-search').focus({preventScroll:true});schedulePlanSearch(0);return;
        case 'submit-plan':
          if(submitting)return;submitting=true;button.disabled=true;
          try {const cpu=$('plan-cpu').value;if(!cpu)throw new Error('没有可用的合成 CPU。');const craftingId=$('plan-cpu').selectedOptions[0]?.dataset.craftingId;const result=await action('submit',{plan:planId,cpu,requestId,...(craftingId?{craftingId}:{})});selectedTask=result.taskId || result.id;$('modal').close();navigate('crafting');await render();toast('订单已记录，等待 AE 接收。');}finally{submitting=false;button.disabled=false;}return;
        case 'task':selectedTask=button.dataset.id;materialKey="";await render();return;
        case 'material':materialKey=button.dataset.key;await render();return;
        case 'pause':case 'cancel':if(command==='cancel'&&!confirm('确定取消这项合成任务？'))return;await action(command,{id:button.dataset.id,craftingId:button.dataset.craftingId});await render();return;
        case 'chain':case 'plan-chain':chain={key:button.dataset.key,task:command==='plan-chain'?planId:button.dataset.task || '',mode:command==='plan-chain'||button.dataset.task?'actual':'patterns'};if($('modal').open)$('modal').close();navigate('chain');await render();return;
        case 'recenter':chain.key=button.dataset.key;await render();return;
        case 'transfers':window.webTransfers.select(button.dataset.key);navigate('transfers');await render();return;
        case 'expand-chain':chainDepth[button.dataset.direction]=Math.min(2,chainDepth[button.dataset.direction]+1);await render();return;
        case 'center-chain':window.webChainGraph.center();return;
        case 'chain-fit':window.webChainGraph.fit();return;
        case 'chain-zoom-in':window.webChainGraph.zoom(1.25);return;
        case 'chain-zoom-out':window.webChainGraph.zoom(.8);return;
        case 'locate-pattern':{const p=interfaces.find(p=>p.slots.some(s=>s.item?.key===button.dataset.pattern));if(p){inspectedPattern={interface:p.id,slot:p.slots.find(s=>s.item?.key===button.dataset.pattern).slot};navigate('interfaces');await render();}return;}
        case 'chain-mode':chain.mode=button.dataset.mode;await render();return;
        case 'back-tasks':navigate('crafting');await render();return;
        case 'pattern-amount': {
          if(patternAmountBusy || !currentDevice()?.canEdit)return;
          const tools=button.closest('.pattern-amount-tools'),targetDevice=device;
          const input={interface:tools.dataset.interface,slot:Number(tools.dataset.slot),expectedKey:tools.dataset.expectedKey,operation:button.dataset.operation};
          if(input.operation==='set'){
            input.output=Number($('pattern-output').value);input.count=$('pattern-output-count').value.trim();
            if(!/^[1-9][0-9]{0,18}$/.test(input.count))throw new Error(errors.invalid_pattern_amount);
          }
          patternAmountBusy=true;tools.querySelectorAll('button,input,select').forEach(control=>control.disabled=true);
          try{await api(`devices/${targetDevice}/actions/pattern-amount`,input,true);toast('样板原料与产物数量已按比例保存。');}
          catch(error){reportError(error);if(error.status===409)responses.clear();}
          finally{patternAmountBusy=false;if(page==='interfaces' && device===targetDevice)await render();}
          return;
        }
        case 'load-pattern': {
          const data=await view('pattern',{interface:button.dataset.interface,slot:button.dataset.slot});
          pendingPattern={interface:button.dataset.interface,slot:button.dataset.slot};navigate((data.inputs?.length || 0)>9 || (data.outputs?.length || 0)>3?'expanded':'patterns');await render();return;
        }
        case 'task-filter':taskFilter=button.dataset.filter;offsets.crafting=0;await render();return;
        case 'material-filter':materialFilter=button.dataset.filter;await render();return;
        case 'inspect-pattern':inspectedPattern={interface:button.dataset.interface,slot:Number(button.dataset.slot)};await render();return;
        case 'reload-pattern':pendingPattern={interface:editor.interface,slot:editor.slot};await render();return;
        case 'select-slot':selection={side:button.dataset.side,index:Number(button.dataset.index)};await render();return;
        case 'pick':editor[selection.side][selection.index]={...items.get(button.dataset.key),count:editor.crafting?'1':$('slot-count').value||'1'};editor.preview=null;await render();return;
        case 'remove-slot':editor[selection.side][selection.index]=null;editor.preview=null;await render();return;
        case 'clear-draft':editor.inputs=[];editor.outputs=[];editor.preview=null;await render();return;
        case 'pattern-preview': {
          button.disabled=true;
          const inputs=Array.from(editor.inputs,i=>i?{key:i.key,count:'1'}:null);
          const result=await action('pattern-preview',{inputs});editor.preview=result.output || null;
          if(!result.valid)toast('当前九宫格没有匹配的工作台配方。');
          remember([result.output]);await render();return;
        }
        case 'pattern-mode':editor.preview=null;editor.crafting=button.dataset.mode==='crafting';editor.outputs=[];editor.inputs=editor.inputs.slice(0,9).map(i=>i?{...i,count:editor.crafting?'1':i.count}:null);selection={side:'inputs',index:0};await render();return;
        case 'invert':editor.inverted=!editor.inverted;editor.inputs=editor.inputs.slice(0,editor.inverted?8:32);editor.outputs=editor.outputs.slice(0,editor.inverted?32:8);editor.page=0;await render();return;
        case 'encode': {
          button.disabled=true;const pack=list=>Array.from(list, i=>i?{key:i.key,count:String(i.count)}:null);
          const result=await action('encode',{expanded:editor.expanded,crafting:editor.crafting,inverted:editor.inverted,substitute:editor.substitute,beSubstitute:editor.beSubstitute,interface:editor.interface,slot:editor.slot,expectedKey:editor.expectedKey,inputs:pack(editor.inputs),outputs:pack(editor.outputs),overwrite:$('overwrite').checked});editor.expectedKey=result.pattern.key;toast('样板已编码并写入接口。');await render();return;
        }
      }
    } catch(error){reportError(error);if(button.isConnected)button.disabled=false;}
  });
  document.addEventListener('compositionend',event=>{if(event.target.id==='plan-search'){planQuery=event.target.value;schedulePlanSearch();}});
  document.addEventListener('input',event=>{
    if(event.target.id==='requester-item-search'){clearTimeout(requesterPickerTimer);requesterPickerEpoch++;requesterPickerTimer=setTimeout(()=>loadRequesterPicker().catch(reportError),280);return;}
    if(requesterDraft && event.target.id==='requester-quantity')requesterDraft.quantity=event.target.value;
    if(requesterDraft && event.target.id==='requester-batch')requesterDraft.batch=event.target.value;
    if(requesterDraft && ['requester-quantity','requester-batch'].includes(event.target.id))updateRequesterAmountPreviews();
    if(requesterDraft && event.target.id==='requester-enabled')requesterDraft.enabled=event.target.checked;
    if(event.target.id==='plan-search'){planQuery=event.target.value;if(event.isComposing){clearTimeout(planSearchTimer);planSearchEpoch++;}else schedulePlanSearch();return;}
    if(event.target.matches('.auto-pattern-multiplier'))autoPatternMultipliers.set(device+':'+event.target.dataset.recipeId,event.target.value);
    if(event.target.id==='craft-amount')amounts.set(selectedItem,event.target.value);
    if(event.target.id==='slot-count' && editor?.[selection.side]?.[selection.index])editor[selection.side][selection.index].count=event.target.value;
    if(event.target.dataset.search){const key=event.target.dataset.search;search[key]=event.target.value;offsets[key]=0;if(['recipes','recipeOutput','recipeInput'].includes(key))recipePage=0;clearTimeout(debounce);invalidateReads();debounce=setTimeout(()=>render(),280);}
  });
  document.addEventListener('change',async event=>{
    try {
      switch(event.target.id){
        case 'networks':window.webInventory?.drop(device);device=event.target.value;invalidateReads();responses.clear();pageSnapshots.clear();stockCounts.clear();items.clear();selectedItem="";selectedTask="";materialKey="";editor=null;inspectedPattern=null;collapsedInterfaces.clear();genericView='';syncNavigation();await render();break;
        case 'device-view':genericView=event.target.value;await render();break;
        case 'sort':sort=event.target.value;offsets.inventory=0;await render();break;
        case 'write-interface':editor.interface=event.target.value;editor.slot=0;editor.expectedKey=interfaces.find(i=>i.id===editor.interface)?.slots[0]?.item?.key||"";await render();break;
        case 'write-slot':editor.slot=Number(event.target.value);editor.expectedKey=interfaces.find(i=>i.id===editor.interface)?.slots.find(s=>s.slot===editor.slot)?.item?.key||"";await render();break;
        case 'pattern-output':patternAmountSelection.index=Number(event.target.value);$('pattern-output-count').value=event.target.selectedOptions[0].dataset.count;break;
        case 'substitute':editor.substitute=event.target.checked;break;
        case 'be-substitute':editor.beSubstitute=event.target.checked;break;
        case 'plan-cpu': {const merge=event.target.selectedOptions[0]?.dataset.merge==='true';$('modal-body').querySelector('[data-do="submit-plan"]').textContent=merge?'确认合并下单':'确认下单';$('plan-merge-status').textContent=merge?'本次数量将追加到所选 CPU 的同类订单；暂停和取消将作用于合并后的整个任务。':'提交时会再次检查库存、网络和权限。产物保留在 ME 网络。';break;}
        case 'slot-count':if(editor[selection.side][selection.index])editor[selection.side][selection.index].count=event.target.value;editor.preview=null;break;
      }
    }catch(error){reportError(error);}
  });
  document.addEventListener('visibilitychange',()=>{if(!document.hidden&&session?.authenticated){directory().then(async()=>{await window.webInventory.refresh(device,inventoryFetch(device));render();}).catch(error=>reportError(error));}});
  window.addEventListener('hashchange',()=>{const next=location.hash.slice(1);if(names[next])navigate(next);});
  document.addEventListener('toggle',event=>{const section=event.target.dataset?.inspectorSection;if(section){if(event.target.open)openInspectorSections.add(section);else openInspectorSections.delete(section);}const id=event.target.dataset?.provider;if(id){if(event.target.open)collapsedInterfaces.delete(id);else collapsedInterfaces.add(id);}},true);
  async function acceptSession(event) {
    const previous=session;session=event.detail;window.webPresentations.reset(session);
    if(previous?.uuid===session.uuid&&previous?.authenticated===session.authenticated)return;
    invalidateReads();window.webInventory?.reset(session);window.webRecipePlanner.reset();planId="";clearTimeout(planSearchTimer);planSearchEpoch++;requesterDraft=null;requesters=[];requesterPickerEpoch++;clearTimeout(requesterPickerTimer);responses.clear();pageSnapshots.clear();stockCounts.clear();items.clear();selectedItem='';$('content').replaceChildren();
    if(!session.authenticated){amounts.clear();device="";devices=[];diagnostics=[];selectedMachine="";search.machines="";offsets.machines=0;machineFilter="all";schemas.clear();editor=null;$('networks').hidden=true;$('modal').close();return;}
    const initial=location.hash.slice(1);page=names[initial]?initial:'inventory';document.querySelectorAll('[data-page]').forEach(el=>el.classList.toggle('active',el.dataset.page===page));
    try{await directory();await render();}catch(error){reportError(error);}
  }
  window.addEventListener('web-presentations-updated',event=>{window.webInventory?.presentations(event.detail?.keys);if(page==='inventory')render();for(const item of items.values())window.webPresentations.apply(item);for(const response of responses.values())window.webPresentations.apply(response.data);for(const value of [tasks,interfaces,editor,recipeData,planView])window.webPresentations.apply(value);if(event.detail?.groupsChanged){for(const key of responses.keys())if(key.startsWith('catalog/items'))responses.delete(key);if(page==='transfers'||page==='recipes'&&!recipeItem)render();}});
  window.addEventListener('web-inventory-updated',event=>{if(event.detail?.device===device&&page==='inventory'&&session?.authenticated){if(event.detail.error)reportError(event.detail.error);render();}});
  window.addEventListener('web-session',acceptSession);
  if(window.webSession)acceptSession({detail:window.webSession});
  setInterval(()=>{if(!document.hidden&&session?.authenticated&&!$('modal').open&&['inventory','crafting','machines','transfers','requesters'].includes(page)&&!busy){if(page==='inventory')window.webInventory.refresh(device,inventoryFetch(device)).then(()=>render()).catch(error=>reportError(error));else render();}},4000);
  setInterval(()=>{if(!document.hidden&&session?.authenticated&&!busy)directory().catch(error=>reportError(error));},15000);
})();
