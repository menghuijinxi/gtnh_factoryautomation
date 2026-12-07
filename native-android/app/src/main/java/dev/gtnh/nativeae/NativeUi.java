package dev.gtnh.nativeae;

import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;

/** Shared visual primitives for the native factory screens. */
final class NativeUi {
    static final int BLUE=0xff007aff,NAVY=0xff1c1c1e,GRAY=0xff8e8e93,PALE=0xfff2f2f7,TRACK=0xffe9e9ee;
    static int dp(Context c,float value){return Math.round(value*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable surface(Context c,int color,float radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;}
    static void pressable(View view,int color,int radius){Context c=view.getContext();view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x14007aff),surface(c,color,radius),surface(c,0xffffffff,radius)));view.setElevation(0);view.setStateListAnimator(null);}
    static IosSegmented segmented(MainActivity app,String[] labels,String[] values,String selected,java.util.function.Consumer<String> changed){return new IosSegmented(app,labels,values,selected,changed);}
    static Switch toggle(MainActivity app,String label,boolean checked){
        Switch control=new Switch(app);control.setText(label);control.setTextSize(14);control.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xffaeaeb2,NAVY}));control.setGravity(Gravity.CENTER_VERTICAL);control.setMinimumHeight(app.dp(44));control.setMinHeight(app.dp(44));control.setPadding(0,app.dp(5),0,app.dp(5));control.setSwitchPadding(app.dp(16));control.setSwitchMinWidth(app.dp(51));control.setShowText(false);control.setSplitTrack(false);control.setThumbTintList(null);control.setTrackTintList(null);control.setButtonDrawable((Drawable)null);control.setElevation(0);control.setStateListAnimator(null);
        StateListDrawable track=new StateListDrawable();track.addState(new int[]{-android.R.attr.state_enabled,android.R.attr.state_checked},toggleTrack(app,0xffb9e5c2));track.addState(new int[]{-android.R.attr.state_enabled},toggleTrack(app,0xffefeff4));track.addState(new int[]{android.R.attr.state_checked},toggleTrack(app,0xff34c759));track.addState(new int[]{},toggleTrack(app,0xffe5e5ea));control.setTrackDrawable(track);
        GradientDrawable thumb=surface(app,Color.WHITE,14);thumb.setSize(app.dp(27),app.dp(27));thumb.setStroke(1,0x0c000000);control.setThumbDrawable(thumb);control.setBackground(new RippleDrawable(ColorStateList.valueOf(0x0d007aff),surface(app,Color.TRANSPARENT,10),surface(app,Color.WHITE,10)));control.setChecked(checked);control.setContentDescription(label);return control;
    }
    private static GradientDrawable toggleTrack(Context context,int color){GradientDrawable shape=surface(context,color,16);shape.setSize(dp(context,51),dp(context,31));return shape;}
    static void styleButton(Button button,boolean primary){
        Context c=button.getContext();button.setAllCaps(false);button.setTextSize(14);button.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));button.setGravity(Gravity.CENTER);button.setMinHeight(dp(c,44));button.setMinimumHeight(dp(c,44));button.setMinWidth(0);button.setMinimumWidth(0);button.setPadding(dp(c,14),0,dp(c,14),0);button.setElevation(0);button.setTranslationZ(0);button.setStateListAnimator(null);button.setBackgroundTintList(null);
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xffaeaeb2,primary?Color.WHITE:BLUE}));
        StateListDrawable backgrounds=new StateListDrawable();backgrounds.addState(new int[]{-android.R.attr.state_enabled},surface(c,0xffe5e5ea,11));backgrounds.addState(new int[]{},surface(c,primary?BLUE:0xffe9e9ee,11));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(primary?0x26ffffff:0x14007aff),backgrounds,surface(c,Color.WHITE,11)));
    }
    static void styleDialog(android.app.AlertDialog dialog){
        Context c=dialog.getContext();Window window=dialog.getWindow();if(window!=null)window.setBackgroundDrawable(surface(c,Color.WHITE,22));
        for(int which:new int[]{android.content.DialogInterface.BUTTON_POSITIVE,android.content.DialogInterface.BUTTON_NEGATIVE,android.content.DialogInterface.BUTTON_NEUTRAL}){
            Button button=dialog.getButton(which);if(button==null)continue;
            button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xffaeaeb2,BLUE}));button.setAllCaps(false);button.setTextSize(14);button.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));button.setMinHeight(dp(c,44));button.setMinimumHeight(dp(c,44));button.setElevation(0);button.setStateListAnimator(null);button.setPadding(dp(c,14),0,dp(c,14),0);button.setBackgroundTintList(null);button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x14007aff),surface(c,Color.TRANSPARENT,9),surface(c,Color.WHITE,9)));
        }
    }
    static final class AlertBuilder extends android.app.AlertDialog.Builder {
        AlertBuilder(Context context){super(context);}
        @Override public android.app.AlertDialog create(){android.app.AlertDialog dialog=super.create();dialog.setOnShowListener(d->styleDialog(dialog));return dialog;}
        @Override public android.app.AlertDialog show(){android.app.AlertDialog dialog=super.show();styleDialog(dialog);return dialog;}
    }
    static void hideKeyboard(android.app.Activity activity){View focus=activity.getCurrentFocus();if(focus!=null){android.view.inputmethod.InputMethodManager keyboard=(android.view.inputmethod.InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);keyboard.hideSoftInputFromWindow(focus.getWindowToken(),0);focus.clearFocus();}}
    static Dialog sheet(MainActivity app,String heading,View content,int height){
        hideKeyboard(app);Dialog dialog=new Dialog(app);LinearLayout shell=app.column();shell.setPadding(app.dp(20),app.dp(12),app.dp(20),app.dp(18));shell.setBackground(surface(app,0xffffffff,24));shell.setOnApplyWindowInsetsListener((view,insets)->{view.setPadding(app.dp(20),app.dp(12),app.dp(20),app.dp(18)+insets.getSystemWindowInsetBottom());return insets;});
        View grip=new View(app);grip.setBackground(surface(app,0xffc7c7cc,3));LinearLayout.LayoutParams gripLp=new LinearLayout.LayoutParams(app.dp(36),app.dp(4));gripLp.gravity=Gravity.CENTER;gripLp.bottomMargin=app.dp(12);shell.addView(grip,gripLp);
        LinearLayout top=app.row();TextView title=app.text(heading,21,NAVY);title.setTypeface(null,1);top.addView(title,new LinearLayout.LayoutParams(0,app.dp(44),1));top.addView(iconButton(app,"close","关闭",dialog::dismiss),new LinearLayout.LayoutParams(app.dp(44),app.dp(44)));shell.addView(top);shell.addView(content,new LinearLayout.LayoutParams(-1,0,1));dialog.setContentView(shell);Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawableResource(android.R.color.transparent);window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams lp=window.getAttributes();lp.dimAmount=.36f;window.setAttributes(lp);window.setGravity(Gravity.BOTTOM);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}
        dialog.show();if(window!=null){WindowInsets insets=app.getWindow().getDecorView().getRootWindowInsets();int bars=insets==null?app.dp(72):insets.getStableInsetTop()+insets.getStableInsetBottom();int available=app.getResources().getDisplayMetrics().heightPixels-bars;window.setLayout(-1,Math.min(height,Math.max(app.dp(320),available)));}return dialog;
    }
    static View iconButton(MainActivity app,String icon,String description,Runnable action){FrameLayout box=new FrameLayout(app);pressable(box,0xfff2f2f7,22);box.setMinimumWidth(app.dp(44));box.setMinimumHeight(app.dp(44));Icon glyph=new Icon(app,icon,icon.equals("close")?GRAY:BLUE);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(app.dp(icon.equals("close")?18:22),app.dp(icon.equals("close")?18:22),Gravity.CENTER);box.addView(glyph,lp);box.setContentDescription(description);box.setOnClickListener(v->action.run());return box;}
    static View nav(MainActivity app,String icon,String name,boolean selected,Runnable action){LinearLayout tab=app.column();tab.setGravity(Gravity.CENTER);pressable(tab,0xffffffff,10);tab.setSelected(selected);tab.setPadding(0,app.dp(6),0,app.dp(4));tab.addView(new Icon(app,icon,selected?BLUE:GRAY),new LinearLayout.LayoutParams(app.dp(23),app.dp(23)));TextView label=app.text(name,10,selected?BLUE:GRAY);label.setGravity(Gravity.CENTER);if(selected)label.setTypeface(null,1);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,app.dp(20));lp.topMargin=app.dp(1);tab.addView(label,lp);tab.setContentDescription(name);tab.setOnClickListener(v->action.run());return tab;}
    static Dialog menu(MainActivity app){LinearLayout content=app.column();TextView caption=app.text("工厂的每个环节，尽在这里",13,GRAY);caption.setPadding(0,0,0,app.dp(16));content.addView(caption);ScrollView scroll=new ScrollView(app);scroll.setVerticalScrollBarEnabled(false);LinearLayout list=app.column();scroll.addView(list);content.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        String[][] groups={{"工作台","网络库存","inventory","box","合成进度","crafting","craft","接口终端","interfaces","interface","请求终端","requesters","request","样板终端","patterns","pattern","增广样板","expanded","expanded"},{"查询与监控","配方查询","recipes","recipe","机器面板","machines","machine","网络状态","device","network"},{"本机资料","物品图鉴","catalog","book","纹理图鉴","textures","texture","我的账号","account","account"}};
        Dialog[] dialog={null};for(String[] group:groups){TextView label=app.text(group[0],12,GRAY);label.setPadding(0,app.dp(12),0,app.dp(10));list.addView(label);for(int start=1;start<group.length;start+=9){LinearLayout row=app.row();for(int i=start;i<Math.min(start+9,group.length);i+=3){String name=group[i],page=group[i+1],icon=group[i+2];boolean selected=page.equals(app.page);LinearLayout tile=app.column();tile.setGravity(Gravity.CENTER);tile.setPadding(app.dp(6),app.dp(13),app.dp(6),app.dp(10));pressable(tile,selected?0xffeaf0ff:0xfff5f7fb,14);tile.addView(new Icon(app,icon,selected?BLUE:0xff506581),new LinearLayout.LayoutParams(app.dp(24),app.dp(24)));TextView title=app.text(name,13,selected?BLUE:NAVY);title.setGravity(Gravity.CENTER);title.setPadding(0,app.dp(9),0,0);tile.addView(title);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,app.dp(91),1);lp.setMargins(0,0,app.dp(8),app.dp(8));row.addView(tile,lp);tile.setOnClickListener(v->{dialog[0].dismiss();if(!app.online&&!page.equals("catalog")&&!page.equals("textures")&&!page.equals("account")){app.login();return;}app.navigate(page);});}while(row.getChildCount()<3)row.addView(new View(app),new LinearLayout.LayoutParams(0,1,1));list.addView(row);}}
        dialog[0]=sheet(app,"全部功能",content,Math.min(app.getResources().getDisplayMetrics().heightPixels-app.dp(55),app.dp(740)));
        return dialog[0];
    }
    static final class Icon extends View{
        final String kind;final Paint p=new Paint(3);final int color;Icon(Context c,String kind,int color){super(c);this.kind=kind;this.color=color;}
        void line(Canvas c,float a,float b,float d,float e){c.drawLine(a,b,d,e,p);}void rect(Canvas c,float l,float t,float r,float b){c.drawRoundRect(l,t,r,b,2,2,p);}
        protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.save();canvas.scale(getWidth()/24f,getHeight()/24f);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.65f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);switch(kind){
            case"menu":line(canvas,4,6,20,6);line(canvas,4,12,16,12);line(canvas,4,18,20,18);break;
            case"close":line(canvas,6,6,18,18);line(canvas,18,6,6,18);break;
            case"refresh":canvas.drawArc(4,4,20,20,40,280,false,p);line(canvas,20,3,20,9);line(canvas,20,9,14,9);break;
            case"search":canvas.drawCircle(10,10,6,p);line(canvas,15,15,21,21);break;
            case"craft":rect(canvas,4,4,20,20);line(canvas,9,7,9,16);line(canvas,9,16,17,16);line(canvas,13,8,13,12);line(canvas,17,7,17,12);break;
            case"account":canvas.drawCircle(12,7,4,p);canvas.drawArc(4,13,20,26,190,160,false,p);break;
            case"recipe":case"book":rect(canvas,4,3,20,21);line(canvas,8,3,8,21);line(canvas,12,8,17,8);line(canvas,12,12,17,12);break;
            case"machine":rect(canvas,4,3,20,21);rect(canvas,7,6,17,12);canvas.drawCircle(9,17,1,p);line(canvas,14,17,17,17);break;
            case"network":canvas.drawCircle(12,5,3,p);rect(canvas,2,16,8,22);rect(canvas,16,16,22,22);line(canvas,12,8,12,12);line(canvas,5,12,19,12);line(canvas,5,12,5,16);line(canvas,19,12,19,16);break;
            case"request":rect(canvas,4,4,20,20);line(canvas,8,9,16,9);line(canvas,8,13,16,13);line(canvas,8,17,12,17);break;
            case"interface":rect(canvas,3,4,21,20);for(int i=0;i<3;i++){line(canvas,7+i*5,8,7+i*5,16);}break;
            case"pattern":case"expanded":case"texture":for(int x=0;x<2;x++)for(int y=0;y<2;y++)rect(canvas,3+x*11,3+y*11,10+x*11,10+y*11);break;
            default:Path box=new Path();box.moveTo(12,2);box.lineTo(21,7);box.lineTo(21,17);box.lineTo(12,22);box.lineTo(3,17);box.lineTo(3,7);box.close();canvas.drawPath(box,p);line(canvas,3,7,12,12);line(canvas,21,7,12,12);line(canvas,12,12,12,22);break;
        }canvas.restore();}
    }
}
