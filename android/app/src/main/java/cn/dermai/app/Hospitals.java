package cn.dermai.app;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

/** User-initiated, approximate-area OSM lookup. No autocomplete or background polling. */
public final class Hospitals {
    private Hospitals() {}
    private static final String PHOTON = "https://photon.komoot.io/";
    private static final String OVERPASS = "https://overpass-api.de/api/interpreter?data=";
    private static final int MAX_BYTES = 512 * 1024;
    private static long last;

    private static IOException unavailable() {
        return new IOException("暂时无法核实附近的宠物医院，请直接在地图中查找。");
    }

    private static boolean valid(double lat, double lon) {
        return Math.abs(lat)<=90 && Math.abs(lon)<=180 && (lat!=0 || lon!=0);
    }

    public static JSONArray find(String area, Double lat, Double lng) throws Exception {
        boolean gps = lat != null || lng != null;
        String place = area == null || gps ? "" : area.trim();
        if (gps ? lat==null || lng==null || !valid(lat,lng)
                : !place.matches("[\\u3400-\\u9fff·（）() -]{2,28}") || place.matches(".*(?:栋|单元|室|号楼|门牌).*"))
            throw new IllegalArgumentException("请提供有效定位或只填写城市、区县、公共地标。");
        synchronized (Hospitals.class) {
            long now = System.nanoTime();
            if(last!=0 && now-last < TimeUnit.SECONDS.toNanos(2)) throw unavailable();
            last=now;
        }
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<JSONArray> result = worker.submit(() -> lookup(place,lat,lng,gps));
            return result.get(9300,TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException e) {
            throw unavailable();
        } finally {
            worker.shutdownNow();
        }
    }

    private static JSONObject get(String address,int ms) throws Exception {
        if(Thread.currentThread().isInterrupted()) throw unavailable();
        HttpsURLConnection c=(HttpsURLConnection)new URL(address).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(ms);
            c.setReadTimeout(ms);
            c.setRequestProperty("User-Agent","DermAI-PetSkin/1.0");
            c.setRequestProperty("Accept","application/json, application/geo+json");
            if(c.getResponseCode()!=200 || c.getContentLengthLong()>MAX_BYTES) throw unavailable();
            try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buf=new byte[8192];
                int n;
                while((n=in.read(buf))>=0) {
                    if(out.size()+n>MAX_BYTES || Thread.currentThread().isInterrupted()) throw unavailable();
                    out.write(buf,0,n);
                }
                return new JSONObject(out.toString("UTF-8"));
            }
        } finally {
            c.disconnect();
        }
    }

    private static String field(JSONObject o,String key) {
        if(o==null || o.isNull(key)) return "";
        String s=o.optString(key,"");
        if(s.length()>150 || s.contains("<") || s.contains(">")) return "";
        return s.replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
    }

    private static String phone(JSONObject meta) {
        for (String key : new String[]{"phone","contact:phone","mobile"}) {
            for(String s:field(meta,key).split("[;,，；/]")) {
                String number=s.replaceAll("[ ()-]","");
                if(number.matches("\\+?[0-9]{7,16}")) return number;
            }
        }
        return "";
    }

    private static int meters(double a, double b, double x, double y) {
        double r=Math.PI/180;
        double d=Math.pow(Math.sin((a-x)*r/2),2) + Math.cos(a*r)*Math.cos(x*r)*Math.pow(Math.sin((b-y)*r/2),2);
        return (int)Math.round(12742000*Math.asin(Math.sqrt(Math.min(1,d))));
    }

    private static JSONArray lookup(String area, Double lat, Double lng,boolean gps) throws Exception {
        if(!gps) {
            JSONArray hits=get(PHOTON+"api/?limit=5&q="+URLEncoder.encode(area,"UTF-8"),3300).getJSONArray("features");
            for(int i=0;i<Math.min(5,hits.length());i++){
                JSONObject f=hits.getJSONObject(i), g=f.getJSONObject("geometry");
                if(!"CN".equals(field(f.optJSONObject("properties"),"countrycode")) || !"Point".equals(field(g,"type"))) continue;
                JSONArray xy=g.getJSONArray("coordinates");
                if(!valid(xy.optDouble(1),xy.optDouble(0))) continue;
                lat=xy.getDouble(1);
                lng=xy.getDouble(0);
                break;
            }
            if(lat==null) return new JSONArray();
        }
        String a=String.format(Locale.US,"%.2f",lat), b=String.format(Locale.US,"%.2f",lng);
        JSONArray rows;
        boolean photon=false;
        try {
            String query="[out:json][timeout:4];nwr[amenity=veterinary](around:15000,"+a+","+b+");out center 80;";
            JSONObject data=get(OVERPASS+URLEncoder.encode(query,"UTF-8"),3000);
            if(data.has("remark")) throw unavailable();
            rows=data.getJSONArray("elements");
        } catch(Exception ignored) {
            if(!gps) Thread.sleep(1100);
            rows=get(PHOTON+"reverse?lat="+a+"&lon="+b+"&radius=15&include=osm.amenity.veterinary&limit=25",3900)
                .getJSONArray("features");
            photon=true;
        }
        List<JSONObject> found=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(int i=0;i<Math.min(rows.length(),80);i++) {
            JSONObject row=rows.optJSONObject(i);
            if(row==null) continue;
            JSONObject p=row.optJSONObject(photon?"properties":"tags");
            if(p==null) continue;
            double x,y;
            String type;
            long id;
            if(photon) {
                if(!"amenity".equals(field(p,"osm_key")) || !"veterinary".equals(field(p,"osm_value"))) continue;
                JSONObject g=row.optJSONObject("geometry");
                if(!"Point".equals(field(g,"type"))) continue;
                JSONArray xy=g.optJSONArray("coordinates");
                if(xy==null) continue;
                x=xy.optDouble(1); y=xy.optDouble(0);
                String kind=field(p,"osm_type");
                type="N".equals(kind)?"node":"W".equals(kind)?"way":"R".equals(kind)?"relation":"";
                id=p.optLong("osm_id",0);
            } else {
                if(!"veterinary".equals(field(p,"amenity"))) continue;
                JSONObject pos=row.optJSONObject("center");
                if(pos==null) pos=row;
                x=pos.optDouble("lat"); y=pos.optDouble("lon");
                type=field(row,"type");
                id=row.optLong("id",0);
            }
            if(!valid(x,y) || !type.matches("node|way|relation") || id<1) continue;
            JSONObject meta=photon?p.optJSONObject("extra"):p;
            if("yes".equals(field(meta,"disused")) || "yes".equals(field(meta,"abandoned"))) continue;
            String name=field(p,"name:zh");
            if(name.isEmpty()) name=field(p,"name");
            if(name.isEmpty() || name.matches(".*(?:已停业|已关闭|暂停营业|研究所|停车场|公交站).*")) continue;
            int distance=meters(lat,lng,x,y);
            String url="https://www.openstreetmap.org/"+type+"/"+id;
            if(distance>16000 || !seen.add(url)) continue;
            String address=field(p,"addr:full");
            if(address.isEmpty()) {
                for(String k:new String[]{"city","district","street","housenumber"})
                    address+=field(p,(photon?"":"addr:")+k);
            }
            found.add(new JSONObject().put("name",name).put("address",address).put("phone",phone(meta))
                .put("distance",distance).put("lat",x).put("lng",y).put("osmUrl",url));
        }
        Collections.sort(found,(u,v)->Integer.compare(u.optInt("distance"),v.optInt("distance")));
        JSONArray out=new JSONArray();
        for(JSONObject item:found) {
            if(!gps) item.put("distance",JSONObject.NULL);
            out.put(item);
            if(out.length()==8) break;
        }
        return out;
    }
}
