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
    @Test fun testedUnityProfileUsesArmbat() {
        val game=target.copy(engine=Pv7EngineFingerprint("unity","4.6.9f1","libunity.so"))
        val profile=Pv7CompatibilityProfile("test-arm",game.packageId,versions=listOf("1"),abis=listOf("armeabi-v7a"),engines=listOf("unity"),recommendedModules=listOf(arm.id),tested=true,playable=true)
        val plan=Pv7CatalogResolver.resolve(game,listOf(arm,unity),listOf(profile))
        check(plan.selectedModuleIds==setOf(arm.id))
        check(Pv7GuestBackend.canProceed(game,plan))
        val empty=Pv7CatalogResolver.resolve(game,listOf(arm,unity),listOf(profile),emptySet())
        check(!Pv7GuestBackend.canProceed(game,empty))
        val other=game.copy(versionName="2")
        check(Pv7CatalogResolver.resolve(other,listOf(arm,unity),listOf(profile)).selectedModuleIds==setOf(unity.id))
    }
}
