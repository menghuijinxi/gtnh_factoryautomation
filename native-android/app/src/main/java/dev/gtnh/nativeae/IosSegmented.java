package dev.gtnh.nativeae;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import java.util.function.Consumer;

/** Native segmented selection with a shared track and an independent 44dp hit target. */
final class IosSegmented extends FrameLayout {
    private final String[] values;
    private final Segment[] segments;
    private final View thumb;
    private final Consumer<String> onChanged;
    private int selectedIndex;

    IosSegmented(Context context,String[] labels,String[] values,String selected,Consumer<String> changed){
        super(context);
        if(labels==null||values==null||labels.length!=values.length||labels.length<2||labels.length>4)throw new IllegalArgumentException("A segmented control needs 2–4 label/value pairs");
        this.values=values.clone();this.onChanged=changed;segments=new Segment[labels.length];
        setTag("ios-segmented-control");setMinimumHeight(NativeUi.dp(context,44));setClipChildren(false);setClipToPadding(false);
        View track=new View(context);track.setBackground(NativeUi.surface(context,NativeUi.TRACK,9));
        LayoutParams trackLp=new LayoutParams(-1,NativeUi.dp(context,36),Gravity.CENTER);addView(track,trackLp);
        thumb=new View(context);thumb.setTag("segment-thumb");android.graphics.drawable.GradientDrawable selectedSurface=NativeUi.surface(context,Color.WHITE,7);selectedSurface.setStroke(1,0x10000000);thumb.setBackground(selectedSurface);
        LayoutParams thumbLp=new LayoutParams(0,NativeUi.dp(context,32),Gravity.CENTER_VERTICAL);thumbLp.leftMargin=NativeUi.dp(context,2);addView(thumb,thumbLp);
        LinearLayout choices=new LinearLayout(context);choices.setOrientation(LinearLayout.HORIZONTAL);addView(choices,new LayoutParams(-1,NativeUi.dp(context,44),Gravity.CENTER));
        for(int i=0;i<labels.length;i++){
            final int index=i;Segment label=new Segment(context);label.setText(labels[i]);label.setTextSize(13);label.setTextColor(NativeUi.NAVY);label.setGravity(Gravity.CENTER);label.setMaxLines(1);label.setPadding(NativeUi.dp(context,2),0,NativeUi.dp(context,2),0);label.setMinimumHeight(NativeUi.dp(context,44));label.setFocusable(true);label.setClickable(true);label.setTag("segment-"+values[i]);label.setContentDescription(labels[i]);label.setOnClickListener(v->select(index,true,true));
            segments[i]=label;choices.addView(label,new LinearLayout.LayoutParams(0,-1,1));if(values[i].equals(selected))selectedIndex=i;
        }
        updateLabels();
    }

    String value(){return values[selectedIndex];}
    void setValue(String value){for(int i=0;i<values.length;i++)if(values[i].equals(value)){select(i,false,false);return;}}

    private void select(int index,boolean notify,boolean animate){
        if(!isEnabled()||index==selectedIndex)return;
        selectedIndex=index;updateLabels();moveThumb(animate);
        if(notify&&onChanged!=null)onChanged.accept(values[index]);
    }
    private void updateLabels(){for(int i=0;i<segments.length;i++){segments[i].setSelected(i==selectedIndex);segments[i].setTypeface(Typeface.create("sans-serif",i==selectedIndex?Typeface.BOLD:Typeface.NORMAL));}}
    private void moveThumb(boolean animate){
        float target=(getWidth()-NativeUi.dp(getContext(),4))*selectedIndex/(float)segments.length;
        thumb.animate().cancel();if(animate&&getWidth()>0)thumb.animate().translationX(target).setDuration(180).setInterpolator(new AccelerateDecelerateInterpolator()).start();else thumb.setTranslationX(target);
    }
    @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight){super.onSizeChanged(width,height,oldWidth,oldHeight);moveThumb(false);}
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        super.onMeasure(widthSpec,MeasureSpec.makeMeasureSpec(Math.max(NativeUi.dp(getContext(),44),MeasureSpec.getSize(heightSpec)),MeasureSpec.getMode(heightSpec)==MeasureSpec.EXACTLY?MeasureSpec.EXACTLY:MeasureSpec.AT_MOST));
        // Resolve against the parent's measured width during this pass. Updating LayoutParams
        // in onSizeChanged happens after measurement and can leave a zero-width thumb on screen.
        int width=Math.max(0,(getMeasuredWidth()-NativeUi.dp(getContext(),4))/segments.length);
        LayoutParams lp=(LayoutParams)thumb.getLayoutParams();lp.width=width;
        thumb.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(NativeUi.dp(getContext(),32),MeasureSpec.EXACTLY));
    }
    @Override public void setEnabled(boolean enabled){super.setEnabled(enabled);if(segments!=null)for(Segment segment:segments)if(segment!=null)segment.setEnabled(enabled);setAlpha(enabled?1f:.45f);}

    private static final class Segment extends TextView {
        Segment(Context context){super(context);}
        @Override public CharSequence getAccessibilityClassName(){return RadioButton.class.getName();}
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setCheckable(true);info.setChecked(isSelected());info.setSelected(isSelected());}
    }
}
