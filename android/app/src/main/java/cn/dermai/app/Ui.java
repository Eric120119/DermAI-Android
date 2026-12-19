package cn.dermai.app;

import android.app.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

abstract class Ui extends Activity {
    static final int NAVY=0xff112c50,BLUE=0xff275ff0,MUTED=0xff596f8b,SOFT=0xff758aa5,ICE=0xffedf4ff,
            LINE=0xffdce9fb,WHITE=Color.WHITE,RED=0xffbd354a,TEAL=0xff067d76,AMBER=0xff9e5513;
    static final int F=-1,W=-2,C=Gravity.CENTER,CV=Gravity.CENTER_VERTICAL;
    int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    int unit(int v){return v<0?v:dp(v);}
    LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setGravity(CV);return v;}
    LinearLayout col(){LinearLayout v=row();v.setOrientation(LinearLayout.VERTICAL);v.setGravity(Gravity.START);return v;}
    <T extends View> T add(LinearLayout box,T view,int w,int h,float weight,int x,int y,int r,int b){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(unit(w),unit(h),weight);
        p.setMargins(dp(x),dp(y),dp(r),dp(b));box.addView(view,p);return view;
    }
    <T extends View> T add(LinearLayout box,T view,int w,int h){return add(box,view,w,h,0,0,0,0,0);}
    <T extends View> T put(LinearLayout box,T view,int t){return add(box,view,F,W,0,0,t,0,0);}
    void gap(LinearLayout b,int w){add(b,new Space(this),w,1);}
    void grow(LinearLayout b){add(b,new Space(this),0,1,1,0,0,0,0);}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    GradientDrawable round(int color,int radius,int border){
        GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(radius));
        if(border!=0)b.setStroke(Math.max(1,dp(.85f)),border);return b;
    }
    GradientDrawable blue(int r){
        GradientDrawable gd=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff579fff,0xff326dfd,0xff3455e9});
        gd.setCornerRadius(dp(r));return gd;
    }
    void card(View v,int r){v.setBackground(round(WHITE,r,0xffe0ebfb));v.setElevation(dp(2));if(Build.VERSION.SDK_INT>=28){v.setOutlineAmbientShadowColor(0xff6f9ac8);v.setOutlineSpotShadowColor(0xff749aca);}}
    LinearLayout block(LinearLayout b){
        LinearLayout v=put(b,col(),12);card(v,20);pad(v,17,16);return v;
    }
    TextView label(String s,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);
        v.setIncludeFontPadding(false);v.setLineSpacing(dp(3),1.05f);
        if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);return v;
    }
    TextView note(String s){return label(s,14,MUTED,false);}
    TextView centered(String s,int size,int color,boolean bold){TextView v=label(s,size,color,bold);v.setGravity(C);return v;}
    EditText field(String hint){
        EditText e=new EditText(this);e.setTextColor(NAVY);e.setHintTextColor(0xff8296ae);e.setTextSize(16);
        e.setHint(hint);e.setSingleLine();e.setBackground(round(0xfff6f9ff,15,LINE));pad(e,13,12);e.setMinHeight(dp(48));
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});return e;
    }
    ImageView icon(int res,int color,int size){
        ImageView v=new ImageView(this);v.setImageResource(res);v.setColorFilter(color);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);v.setMinimumWidth(dp(size));v.setMinimumHeight(dp(size));return v;
    }
    <T extends View> T tap(T view,Runnable action){
        view.setClickable(true);view.setFocusable(true);
        view.setForeground(new RippleDrawable(ColorStateList.valueOf(0x26376fff),null,round(WHITE,20,0)));
        view.setOnClickListener(x->action.run());return view;
    }
    ImageView btn(int res,String desc,int color,int size,int iconSize,Runnable action){
        ImageView v=icon(res,color,size);pad(v,(size-iconSize)/2,(size-iconSize)/2);v.setContentDescription(desc);return tap(v,action);
    }
    TextView button(String s,boolean primary,Runnable action){
        TextView t=centered(s,15,primary?WHITE:BLUE,true);t.setBackground(primary?blue(17):round(ICE,17,0));t.setMinHeight(dp(48));pad(t,12,12);return tap(t,action);
    }
    LinearLayout item(LinearLayout list,int ic,String title,String desc,Runnable a){
        LinearLayout v=row();v.setMinimumHeight(dp(58));ImageView img=add(v,icon(ic,BLUE,21),40,40);
        img.setBackground(round(ICE,14,0));pad(img,9,9);
        LinearLayout line=add(v,col(),0,W,1,12,7,8,7);
        put(line,label(title,16,NAVY,true),0);if(desc!=null&&!desc.isEmpty())put(line,label(desc,13,MUTED,false),4);
        if(a!=null){add(v,icon(R.drawable.i_chevron_right,SOFT,18),18,18);tap(v,a);}
        put(list,v,1);return v;
    }
    ScrollView scroll(LinearLayout content){
        ScrollView sv=new ScrollView(this);sv.setVerticalScrollBarEnabled(false);sv.setFillViewport(true);sv.setClipToPadding(false);
        sv.addView(content,new ViewGroup.LayoutParams(F,W));return sv;
    }
    void hideKeys(){View f=getCurrentFocus();if(f!=null){getSystemService(InputMethodManager.class).hideSoftInputFromWindow(f.getWindowToken(),0);f.clearFocus();}}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    void confirm(String title,String msg,String ok,Runnable yes){
        hideKeys();new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setNegativeButton("取消",null).setPositiveButton(ok,(d,w)->yes.run()).show();
    }
    final class Sheet {
        final Dialog d=new Dialog(Ui.this);final LinearLayout body=col();
        Sheet(String title){
            hideKeys();d.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout b=col();b.setBackground(round(WHITE,27,0));b.setPadding(dp(20),dp(14),dp(20),dp(26));
            LinearLayout hd=put(b,row(),0);add(hd,label(title,21,NAVY,true),0,W,1,0,0,0,0);
            add(hd,btn(R.drawable.i_x,"关闭",MUTED,44,22,d::dismiss),44,44);
            put(b,body,8);ScrollView s=scroll(b);s.setFillViewport(false);
            d.setContentView(s);d.setCanceledOnTouchOutside(true);Window w=d.getWindow();
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));w.setGravity(Gravity.BOTTOM);w.setDimAmount(.32f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            d.show();w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels,dp(540)),W);
        }
        Runnable done(Runnable then){return ()->{d.dismiss();then.run();};}
        void choice(int i,String t,String more,Runnable a){item(body,i,t,more,done(a));}
    }
}
