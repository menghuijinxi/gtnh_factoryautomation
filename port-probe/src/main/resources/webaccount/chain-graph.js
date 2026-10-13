"use strict";
// Local D3 7.9.0 (ISC) handles interaction; Dagre 1.1.5 (MIT) lays out full node rectangles.
window.webChainGraph = (() => {
  let viewport, stage, graph, behavior, observer, selected, signature;
  const width=160, height=164;
  function destroy() {
    observer?.disconnect();observer=null;
    if(viewport)d3.select(viewport).interrupt().on('.zoom',null);
    viewport=stage=graph=behavior=null;signature=null;
  }
  function transform(value,animate=false) {
    const selection=d3.select(viewport);
    (animate?selection.transition().duration(180):selection).call(behavior.transform,value);
  }
  function center(animate=true) {
    if(!viewport || !graph?.hasNode(selected))return;
    const node=graph.node(selected), k=d3.zoomTransform(viewport).k;
    transform(d3.zoomIdentity.translate(viewport.clientWidth/2-node.x*k,viewport.clientHeight/2-node.y*k).scale(k),animate);
  }
  function fit() {
    if(!viewport)return;
    const size=graph.graph(),k=Math.max(.2,Math.min(1,(viewport.clientWidth-40)/size.width,(viewport.clientHeight-40)/size.height));
    transform(d3.zoomIdentity.translate((viewport.clientWidth-size.width*k)/2,(viewport.clientHeight-size.height*k)/2).scale(k),true);
  }
  function mount(element,edges,centerKey) {
    if(!element)return;
    if(viewport===element && signature===element.dataset.layout){
      const label=document.getElementById('chain-scale');if(label)label.textContent=Math.round(d3.zoomTransform(viewport).k*100)+'%';
      return;
    }
    destroy();viewport=element;stage=element.querySelector('.chain-stage');selected=centerKey;signature=element.dataset.layout;
    graph=new dagre.graphlib.Graph({multigraph:true}).setGraph({rankdir:'LR',nodesep:32,ranksep:32,marginx:30,marginy:30}).setDefaultEdgeLabel(()=>({}));
    for(const button of element.querySelectorAll('.graph-node'))graph.setNode(button.dataset.key,{width,height});
    edges.forEach((edge,index)=>graph.setEdge(edge.from,edge.to,{edge,width:Math.max(32,window.webNumbers.quantity(edge.amount).length*9+12),height:22},String(index)));
    dagre.layout(graph);
    for(const button of element.querySelectorAll('.graph-node')){
      const node=graph.node(button.dataset.key);
      button.style.left=(node.x-width/2)+'px';button.style.top=(node.y-height/2)+'px';
    }
    const size=graph.graph();stage.style.width=size.width+'px';stage.style.height=size.height+'px';
    const svg=d3.select(element.querySelector('svg')).attr('width',size.width).attr('height',size.height),paths=svg.select('.chain-edge-paths');paths.selectAll('*').remove();
    const line=d3.line().x(point=>point.x).y(point=>point.y).curve(d3.curveBasis);
    for(const id of graph.edges()){
      const link=graph.edge(id);
      paths.append('path').attr('d',line(link.points)).attr('marker-end','url(#chain-arrow)')
        .append('title').text('样板加工 · 用量 ×'+window.webNumbers.full(link.edge.amount));
      paths.append('text').attr('x',link.x).attr('y',link.y).attr('text-anchor','middle')
        .text('×'+window.webNumbers.quantity(link.edge.amount))
        .append('title').text('用量 ×'+window.webNumbers.full(link.edge.amount));
    }
    behavior=d3.zoom().scaleExtent([.2,2]).extent(()=>[[0,0],[viewport.clientWidth,viewport.clientHeight]])
      .on('zoom',event=>{
        if(viewport!==element)return;
        stage.style.transform=`translate(${event.transform.x}px, ${event.transform.y}px) scale(${event.transform.k})`;
        const label=document.getElementById('chain-scale');if(label)label.textContent=Math.round(event.transform.k*100)+'%';
      });
    d3.select(viewport).call(behavior).on('dblclick.zoom',null);
    transform(d3.zoomIdentity.scale(.9));center(false);
    let previousWidth=viewport.clientWidth, previousHeight=viewport.clientHeight;
    observer=new ResizeObserver(()=>{
      if(viewport!==element || !viewport.clientWidth)return;
      if(!previousWidth)center(false);
      else if(previousWidth!==viewport.clientWidth || previousHeight!==viewport.clientHeight){
        const current=d3.zoomTransform(viewport);
        transform(d3.zoomIdentity.translate(current.x+(viewport.clientWidth-previousWidth)/2,
          current.y+(viewport.clientHeight-previousHeight)/2).scale(current.k));
      }
      previousWidth=viewport.clientWidth;previousHeight=viewport.clientHeight;
    });observer.observe(viewport);
  }
  return {mount,destroy,center,fit,zoom:factor=>{if(viewport)d3.select(viewport).transition().duration(150).call(behavior.scaleBy,factor);}};
})();
