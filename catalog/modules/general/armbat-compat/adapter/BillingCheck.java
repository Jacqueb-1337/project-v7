import dev.armbat.GuestPlayBilling;
public class BillingCheck {
 static String app="example.game",store="com.android.vending",action="com.android.vending.billing.InAppBillingService.BIND";
 static int count;
 static void t(boolean want,boolean enabled,String host,String guest,String archive,String a,String target,String component,int flags){
 if(GuestPlayBilling.INSTANCE.eligible(enabled,host,guest,archive,a,target,component,flags)!=want)throw new AssertionError("Case "+count);count++;
 }
 public static void main(String[] args){
 t(true,true,app,app,app,action,store,null,1);
 t(true,true,app,app,app,action,null,store,1);
 t(false,false,app,app,app,action,store,null,1);
 t(false,true,"wrapper",app,app,action,store,null,1);
 t(false,true,app,"other",app,action,store,null,1);
 t(false,true,app,app,null,action,store,null,1);
 t(false,true,app,app,app,"other.action",store,null,1);
 t(false,true,app,app,app,action,"other",null,1);
 t(false,true,app,app,app,action,null,null,1);
 t(false,true,app,app,app,action,store,"other",1);
 t(false,true,app,app,app,action,store,null,0);
 t(false,true,app,app,app,action,store,null,65);
 System.out.println(count+"/12 compiled billing eligibility checks passed");
 }
}