package app.midiahub

/** Scripts do navegador invisível: CÓPIAS EXATAS dos do app Android (Platform.kt). */
object WebJs {
    val FILL = """
(function(q){
  var sels=['input[type=search]','input[name=s]','input[name=q]','input[name=search]','input[name=query]','input[name=keyword]','input[name=term]','input[name=searchword]','input[name=story]','input[placeholder*=earch i]','input[placeholder*=usca i]','input[placeholder*=igite i]','input[placeholder*=ome i]','input[placeholder*=esquis i]','input[placeholder*=rocur i]','input[type=text]'];
  var el=null;
  for(var i=0;i<sels.length&&!el;i++){
    var l=document.querySelectorAll(sels[i]);
    for(var j=0;j<l.length;j++){
      var e=l[j];
      if(e.disabled||e.type=='hidden'||e.type=='password')continue;
      if(i==sels.length-1){var r=e.getBoundingClientRect(); if(r.width<=0)continue;}
      el=e;break;
    }
  }
  if(!el)return 'NOINPUT';
  el.focus();
  var d=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value');
  if(d&&d.set)d.set.call(el,q);else el.value=q;
  el.dispatchEvent(new Event('input',{bubbles:true}));
  el.dispatchEvent(new Event('change',{bubbles:true}));
  var k=function(t){el.dispatchEvent(new KeyboardEvent(t,{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));};
  k('keydown');k('keypress');k('keyup');
  var f=el.form;
  if(f){
    var b=f.querySelector('button[type=submit],input[type=submit],button:not([type])');
    if(b){b.click();}else if(f.requestSubmit){f.requestSubmit();}else{f.submit();}
  }
  return 'OK';
})
"""
    val CLICK_MORE = """
(function(){
  var rxA=/^(ver|mostrar|exibir|carregar|load|show|view|see|expandir|expand|leia|read|abrir|open)\s*(mais|tudo|todos|todas|todo|all|more|full|everything|completo|completa)\b/i;
  var rxB=/^(todos|all)\s+(os\s+|as\s+)?(cap[ií]tulos|chapters|epis[oó]dios|episodes|p[aá]ginas|pages|resultados|results|v[ií]deos|videos)/i;
  var rxC=/^(mais|more)\s*(cap[ií]tulos|chapters|epis[oó]dios|episodes|resultados|results|v[ií]deos|videos|p[aá]ginas|pages|itens|items)?\s*\.{0,3}$/i;
  var cls='[class*="load-more" i],[class*="loadmore" i],[class*="show-more" i],[class*="showmore" i],[class*="view-all" i],[class*="viewall" i],[class*="view-more" i],[class*="read-more" i],[class*="more-btn" i],[class*="btn-more" i],[id*="load-more" i],[id*="loadmore" i],[id*="view-all" i],[id*="show-more" i],[data-action*="more" i],[data-role*="more" i]';
  var n=0, els=document.querySelectorAll('a,button,summary,span,div,li,p,label,input[type=button],input[type=submit],[role=button],[onclick],'+cls);
  for(var i=0;i<els.length;i++){
    var e=els[i]; var leaf=(e.children.length==0||['A','BUTTON','SUMMARY','LABEL'].indexOf(e.tagName)>=0);
    var t=(e.tagName=='INPUT'?e.value:(leaf?e.textContent:'')).replace(/\s+/g,' ').trim();
    var byCls=false; try{byCls=e.matches(cls);}catch(x){}
    if(t.length>40||/coment|comment|login|entrar|cadastr|sign/i.test(t))continue;
    if(!(byCls&&t.length>=2) && !(t.length>=3&&(rxA.test(t)||rxB.test(t)||rxC.test(t))))continue;
    if(e.closest&&e.closest('nav,header,footer,aside'))continue;
    if(e.getClientRects().length==0)continue; var cs=window.getComputedStyle(e); if(cs.visibility=='hidden'||cs.display=='none')continue;   // vale por existir na página (o navegador invisível não tem tela)
    if(e.disabled||e.getAttribute('aria-disabled')=='true'||e.getAttribute('data-clicked-by-app'))continue;
    var href=e.getAttribute?e.getAttribute('href'):null;
    if(href&&href.charAt(0)!='#'&&href.indexOf('javascript')!=0)continue;
    try{e.scrollIntoView({block:'center'});}catch(x){}
    try{e.click();e.setAttribute('data-clicked-by-app',String((+e.getAttribute('data-clicked-by-app')||0)+1));n++;}catch(x){}
    if(n>=3)break;
  }
  return n;
})()
"""
    val AGE_GATE = """
(function(){
  var rx=/^(habilitar conte[uú]do adulto|ativar conte[uú]do adulto|mostrar conte[uú]do adulto|liberar conte[uú]do adulto|sou maior de (18|idade).{0,20}|tenho (mais de )?18 anos.{0,20}|i am (over )?18.{0,20}|i'm (over )?18.{0,20}|i am 18 or older|enter site|enter|enable adult content|show adult content|confirmo.{0,30}18.{0,10})$/i;
  var els=document.querySelectorAll('a,button,div[role=button],span,[onclick]'), n=0;
  for(var i=0;i<els.length;i++){
    var e=els[i]; var t=(e.children.length<=2?e.textContent:'').replace(/\s+/g,' ').trim();
    if(t.length<3||t.length>50||!rx.test(t)||e.getClientRects().length==0||e.getAttribute('data-age-clicked'))continue;
    var href=e.getAttribute('href'); if(href&&href.charAt(0)!='#'&&href.indexOf('javascript')!=0)continue;
    try{e.setAttribute('data-age-clicked','1');e.click();n++;}catch(x){}
  }
  return n;
})()
"""
}
