package com.aydin.music;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.audiofx.Visualizer;
import android.view.View;
import java.util.Arrays;

/** FFT spectrum with transient-sensitive low-frequency beat response. */
public class SpectrumView extends View {
  private final Paint paint=new Paint(3);
  private final float[] levels=new float[48];
  private Visualizer visualizer;
  private float beat=0;
  public SpectrumView(Context c){super(c);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
  public void start(){
    stop();
    try {
      visualizer=new Visualizer(0);
      int size=Visualizer.getCaptureSizeRange()[1];
      visualizer.setCaptureSize(size);
      visualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener(){
        @Override public void onWaveFormDataCapture(Visualizer v,byte[] data,int rate){}
        @Override public void onFftDataCapture(Visualizer v,byte[] fft,int rate){
          synchronized(levels){
            float low=0;
            for(int i=0;i<levels.length;i++){
              int bin=2+i*2; float re=fft[bin]; float im=fft[Math.min(bin+1,fft.length-1)];
              float mag=(float)Math.sqrt(re*re+im*im)/48f;
              float value=Math.min(1f,(float)Math.pow(mag,0.72));
              levels[i]=Math.max(value,levels[i]*0.68f);
              if(i<7)low+=value;
            }
            float pulse=Math.min(1f,low/7f); beat=Math.max(pulse,beat*0.72f);
          }
          postInvalidateOnAnimation();
        }
      },Visualizer.getMaxCaptureRate()/2,true,false);
      visualizer.setEnabled(true);
    } catch(Exception ignored){stop();}
  }
  public void stop(){if(visualizer!=null){try{visualizer.setEnabled(false);visualizer.release();}catch(Exception ignored){} visualizer=null;}}
  @Override protected void onDraw(Canvas c){
    super.onDraw(c); float w=getWidth(),h=getHeight(); if(w<=0||h<=0)return;
    float gap= w/72f, barW=gap*.58f, center=h*.5f;
    synchronized(levels){
      for(int i=0;i<levels.length;i++){
        float x=(i+0.5f)*gap; float v=levels[i];
        float bass=i<8?1f+beat*1.7f:1f;
        float bar=Math.max(3,h*.44f*v*bass);
        paint.setColor(i<8?0xff18e6ff:0xffb84dff); paint.setAlpha(180+(int)(75*Math.min(1,v+beat*.3f)));
        c.drawRoundRect(new RectF(x,center-bar,x+barW,center+bar),barW,barW,paint);
      }
    }
    postInvalidateDelayed(32);
  }
}