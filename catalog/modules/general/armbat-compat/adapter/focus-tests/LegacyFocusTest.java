import dev.armbat.Pv7LegacyFocus;
import android.view.View;
import android.view.ViewRootImpl;
public class LegacyFocusTest {
 static void check(boolean a,boolean b,boolean c){if(ViewRootImpl.sAlwaysAssignFocus!=a||View.sAlwaysAssignFocus!=b||View.sCanFocusZeroSized!=c)throw new AssertionError();}
 public static void main(String[] a){check(false,true,false);Pv7LegacyFocus.begin(14);check(true,true,true);Pv7LegacyFocus.restore();check(false,true,false);Pv7LegacyFocus.begin(28);check(false,true,false);Pv7LegacyFocus.begin(0);check(false,true,false);Pv7LegacyFocus.begin(27);check(true,true,true);Pv7LegacyFocus.begin(35);check(false,true,false);Pv7LegacyFocus.restore();check(false,true,false);System.out.println("7 legacy focus assertions passed");}
}
