package studio.luma.album;

import android.graphics.*;
import android.util.Base64;
import ai.onnxruntime.*;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.*;
import studio.luma.album.Library.Item;

final class Analysis {
    static final class Portrait {
        String person;
        float[] vector;
        float x,y,side;
        int frame;
        Portrait(float[] vector,float x,float y,float side,int frame) {
            this.vector=vector; this.x=x; this.y=y; this.side=side; this.frame=frame;
        }
    }
    int detail,light,expression,score,red,green,blue;
    long signature;
    final List<Portrait> faces=new ArrayList<>();

    String encode() {
        try {
            JSONArray list=new JSONArray();
            for(Portrait p:faces) {
                ByteBuffer b=ByteBuffer.allocate(p.vector.length*4);
                b.asFloatBuffer().put(p.vector);
                list.put(new JSONArray().put(p.person).put(p.x).put(p.y).put(p.side).put(p.frame)
                    .put(Base64.encodeToString(b.array(),Base64.NO_WRAP)));
            }
            return new JSONArray().put(detail).put(light).put(expression).put(score).put(red)
                .put(green).put(blue).put(Long.toString(signature)).put(list).toString();
        } catch(JSONException ex){throw new IllegalStateException(ex);}
    }
    static Analysis decode(String value) {
        if(value==null) return null;
        try {
            JSONArray a=new JSONArray(value);
            Analysis r=new Analysis();
            r.detail=a.getInt(0); r.light=a.getInt(1); r.expression=a.getInt(2);
            r.score=a.getInt(3); r.red=a.getInt(4); r.green=a.getInt(5); r.blue=a.getInt(6);
            r.signature=Long.parseLong(a.getString(7));
            JSONArray faces=a.getJSONArray(8);
            for(int i=0;i<faces.length();i++) {
                JSONArray face=faces.getJSONArray(i);
                float[] v=new float[128];
                ByteBuffer.wrap(Base64.decode(face.getString(5),Base64.DEFAULT)).asFloatBuffer().get(v);
                Portrait p=new Portrait(v,(float)face.getDouble(1),(float)face.getDouble(2),
                    (float)face.getDouble(3),face.getInt(4));
                p.person=face.getString(0);
                r.faces.add(p);
            }
            return r;
        } catch(Exception e){return null;}
    }

    private void measure(Bitmap source) {
        Bitmap b=Bitmap.createScaledBitmap(source,128,128,true);
        int[] pixels=new int[128*128];
        b.getPixels(pixels,0,128,0,0,128,128);
        int clipped=0;
        double sum=0,lap=0;
        for(int k=0;k<pixels.length;k++) {
            int rgb=pixels[k],r=Color.red(rgb),g=Color.green(rgb),bl=Color.blue(rgb);
            red+=r; green+=g; blue+=bl;
            int l=(r*77+g*150+bl*29)>>8;
            if(l<10 || l>245) clipped++;
            sum+=l; pixels[k]=l;
        }
        red/=pixels.length; green/=pixels.length; blue/=pixels.length;
        for(int y=1;y<127;y++) for(int x=1;x<127;x++) {
            int k=y*128+x;
            int diff=4*pixels[k]-pixels[k-1]-pixels[k+1]-pixels[k-128]-pixels[k+128];
            lap+=diff*diff;
        }
        detail=(int)Math.min(100,Math.round(100*Math.log1p(lap/15876)/8.8));
        light=(int)Math.max(0,100-Math.abs(sum/pixels.length-128)*0.53-90.0*clipped/pixels.length);
        Bitmap small=Bitmap.createScaledBitmap(source,9,8,true);
        for(int y=0;y<8;y++) for(int x=0;x<8;x++)
            signature=(signature<<1)|(Color.green(small.getPixel(x,y))>Color.green(small.getPixel(x+1,y))?1:0);
    }
    boolean alike(Analysis b) {
        return Long.bitCount(signature^b.signature)<=15 &&
            Math.abs(red-b.red)+Math.abs(green-b.green)+Math.abs(blue-b.blue)<86;
    }
    static final class Engine implements AutoCloseable {
        final Library db;
        final FaceDetector detector;
        final OrtEnvironment env;
        final OrtSession session;
        final Map<String,List<float[]>> people=new LinkedHashMap<>();
        Engine(Library db,List<Item> list) throws Exception {
            this.db=db;
            env=OrtEnvironment.getEnvironment();
            try(InputStream in=db.app.getAssets().open("sface.onnx");
                OrtSession.SessionOptions opts=new OrtSession.SessionOptions()) {
                opts.setIntraOpNumThreads(2);
                opts.setInterOpNumThreads(1);
                opts.setLoggerId("album");
                // AssetInputStream reports the remaining uncompressed asset length.
                byte[] data=new byte[in.available()];
                new DataInputStream(in).readFully(data);
                session=env.createSession(data,opts);
            }
            detector=FaceDetection.getClient(new FaceDetectorOptions.Builder()
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setMinFaceSize(.07f).build());
            for(Item item:list) if(item.analysis!=null && !item.hidden)
                for(Portrait p:item.analysis.faces) remember(p);
        }
        void remember(Portrait p) {
            List<float[]> examples=people.computeIfAbsent(p.person,k->new ArrayList<>());
            if(examples.size()<8) examples.add(p.vector);
        }
        String closest(float[] v,Set<String> occupied) {
            double best=.435;
            String id=null;
            for(Map.Entry<String,List<float[]>> e:people.entrySet()) {
                if(occupied.contains(e.getKey())) continue;
                double max=-1,avg=0;
                for(float[] sample:e.getValue()) {
                    double dot=0;
                    for(int k=0;k<128;k++) dot+=v[k]*sample[k];
                    max=Math.max(max,dot); avg+=dot;
                }
                double score=.65*max+.35*avg/e.getValue().size();
                if(score>best){best=score;id=e.getKey();}
            }
            return id==null ? UUID.randomUUID().toString():id;
        }
        static final int[] POINTS={FaceLandmark.LEFT_EYE,FaceLandmark.RIGHT_EYE,FaceLandmark.NOSE_BASE,
            FaceLandmark.MOUTH_LEFT,FaceLandmark.MOUTH_RIGHT};
        static final float[] TARGET={38.2946f,51.6963f,73.5318f,51.5014f,56.0252f,71.7366f,41.5493f,92.3655f,70.7299f,92.2041f};

        float[] embed(Bitmap b,Face face) throws Exception {
            float[] xy=new float[10];
            for(int k=0;k<5;k++) {
                FaceLandmark l=face.getLandmark(POINTS[k]);
                if(l==null) return null;
                xy[2*k]=l.getPosition().x; xy[2*k+1]=l.getPosition().y;
            }
            for(int k:new int[]{0,6}) if(xy[k]>xy[k+2]) {
                float x=xy[k],y=xy[k+1]; xy[k]=xy[k+2]; xy[k+1]=xy[k+3]; xy[k+2]=x; xy[k+3]=y;
            }
            float x=0,y=0,u=0,w=0;
            for(int k=0;k<10;k+=2){x+=xy[k];y+=xy[k+1];u+=TARGET[k];w+=TARGET[k+1];}
            x/=5; y/=5; u/=5; w/=5;
            float a=0,d=0,den=0;
            for(int k=0;k<10;k+=2) {
                float dx=xy[k]-x,dy=xy[k+1]-y,du=TARGET[k]-u,dv=TARGET[k+1]-w;
                a+=dx*du+dy*dv; d+=dx*dv-dy*du; den+=dx*dx+dy*dy;
            }
            if(den<10) return null;
            a/=den; d/=den;
            Matrix matrix=new Matrix();
            matrix.setValues(new float[]{a,-d,u-a*x+d*y,d,a,w-d*x-a*y,0,0,1});
            Bitmap crop=Bitmap.createBitmap(112,112,Bitmap.Config.ARGB_8888);
            new Canvas(crop).drawBitmap(b,matrix,new Paint(Paint.FILTER_BITMAP_FLAG));
            int n=112*112;
            int[] rgb=new int[n]; crop.getPixels(rgb,0,112,0,0,112,112);
            float[] input=new float[3*n];
            for(int k=0;k<n;k++){
                input[k]=Color.red(rgb[k]); input[n+k]=Color.green(rgb[k]); input[2*n+k]=Color.blue(rgb[k]);
            }
            try(OnnxTensor tensor=OnnxTensor.createTensor(env,FloatBuffer.wrap(input),new long[]{1,3,112,112});
                OrtSession.Result result=session.run(Collections.singletonMap("data",tensor))) {
                float[] vec=((float[][])result.get(0).getValue())[0];
                double mag=0;
                for(float v:vec) mag+=v*v;
                if(mag<1e-6) return null;
                for(int k=0;k<vec.length;k++) vec[k]/=(float)Math.sqrt(mag);
                return vec;
            }
        }
        Analysis inspect(Item i) throws Exception {
            Analysis r=new Analysis();
            List<Bitmap> frames=db.frames(i,896);
            int index=0,faces=0;
            Set<String> included=new HashSet<>();
            for(Bitmap src:frames) {
                Bitmap b=src.getConfig()==Bitmap.Config.HARDWARE?src.copy(Bitmap.Config.ARGB_8888,false):src;
                if(index==0) r.measure(b);
                if(i.screenshot) break;
                Set<String> occupied=new HashSet<>();
                for(Face f:Tasks.await(detector.process(InputImage.fromBitmap(b,0)),30,TimeUnit.SECONDS)) {
                    Rect rect=f.getBoundingBox();
                    if(rect.width()<38 || Math.abs(f.getHeadEulerAngleY())>48) continue;
                    Float left=f.getLeftEyeOpenProbability(),right=f.getRightEyeOpenProbability(),smile=f.getSmilingProbability();
                    float eyes=left==null||right==null?.65f:Math.min(left,right);
                    r.expression+=Math.round(eyes*78+(smile==null?.4f:smile)*22);
                    faces++;
                    float[] vector=embed(b,f);
                    if(vector==null) continue;
                    String person=closest(vector,occupied);
                    occupied.add(person);
                    if(!included.add(person)) continue;
                    Portrait p=new Portrait(vector,rect.exactCenterX()/b.getWidth(),rect.exactCenterY()/b.getHeight(),
                        (float)Math.max(rect.width(),rect.height())/Math.min(b.getWidth(),b.getHeight()),index);
                    p.person=person; r.faces.add(p); remember(p);
                }
                index++;
            }
            r.expression=faces==0?-1:r.expression/faces;
            r.score=(int)Math.round(faces==0?.67*r.detail+.33*r.light:.45*r.detail+.22*r.light+.33*r.expression);
            return r;
        }
        public void close() {
            detector.close();
            try { session.close(); } catch(OrtException ignored) {}
        }
    }
}
