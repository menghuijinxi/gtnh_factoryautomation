package dev.gtnh.nativeae;

import java.io.IOException;
import java.util.Arrays;
import org.json.*;

/** Machine covers and AE networks share a directory, but expose different views. */
final class DeviceRouting {
    static final String AE="factoryautomation:ae";
    static boolean isAe(JSONObject device){return AE.equals(device.optString("type"));}
    static boolean requiresAe(String page){return Arrays.asList("inventory","crafting","interfaces","requesters","patterns","expanded","transfers").contains(page);}
    static JSONObject find(JSONArray devices,String id){for(int i=0;i<devices.length();i++){JSONObject device=devices.optJSONObject(i);if(device!=null&&!id.isEmpty()&&id.equals(device.optString("id")))return device;}return new JSONObject();}
    static JSONArray networks(JSONArray devices){JSONArray result=new JSONArray();for(int i=0;i<devices.length();i++){JSONObject device=devices.optJSONObject(i);if(device!=null&&isAe(device))result.put(device);}return result;}
    static String selectAe(JSONArray devices,String previous){JSONObject current=find(devices,previous);if(isAe(current))return previous;JSONArray networks=networks(devices);return networks.length()==0?"":networks.optJSONObject(0).optString("id");}
    static String initialDevice(JSONArray devices,String previous){String ae=selectAe(devices,previous);if(!ae.isEmpty())return ae;if(!find(devices,previous).optString("id").isEmpty())return previous;for(int i=0;i<devices.length();i++){JSONObject device=devices.optJSONObject(i);if(device!=null&&!device.optString("id").isEmpty())return device.optString("id");}return "";}
    static String initialPage(JSONArray devices,String id){JSONObject current=find(devices,id);return current.optString("id").isEmpty()||isAe(current)?"inventory":"device";}
    static void requireAeView(JSONObject device,String view)throws IOException{if(!"state".equals(view)&&!isAe(device))throw new IOException("当前设备不是 AE 网络，请选择 ME 网页接口对应的网络");}
}
