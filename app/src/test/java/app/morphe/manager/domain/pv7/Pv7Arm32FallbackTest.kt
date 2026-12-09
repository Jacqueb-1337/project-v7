package app.morphe.manager.domain.pv7
import org.junit.Test
class Pv7Arm32FallbackTest {
    private val arm = Pv7ModuleManifest("armbat-compat","ARMbat","1",Pv7ModuleKind.GENERAL,description="Generic",targets=Pv7TargetSelector(abis=listOf("armeabi-v7a"),engines=listOf("armbat")))
    private val unity = arm.copy(id="unity-4.6-compat",targets=Pv7TargetSelector(abis=listOf("armeabi-v7a"),engines=listOf("unity"),engineVersions=listOf("4.6.*")))
    private val target=Pv7AppTarget("com.example.game","1",setOf("armeabi-v7a"),null)
    @Test fun fallback() {
        fun resolve(t:Pv7AppTarget)=Pv7CatalogResolver.resolve(t,listOf(arm,unity),emptyList()).selectedModuleIds
        check(resolve(target)==setOf(arm.id))
        check(resolve(target.copy(engine=Pv7EngineFingerprint("unity","4.6.1f1","libunity.so")))==setOf(unity.id))
        check(resolve(target.copy(engine=Pv7EngineFingerprint("unity","2019.4.2f1","libunity.so")))==setOf(arm.id))
        check(resolve(target.copy(abis=setOf("armeabi-v7a","arm64-v8a"))).isEmpty())
        check(resolve(target.copy(abis=emptySet())).isEmpty())
    }
}
