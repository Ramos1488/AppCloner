package app.cloner

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.apksig.ApkSigner
import com.reandroid.apk.ApkModule
import com.reandroid.arsc.chunk.xml.ResXmlElement
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate

object Cloner {
    private val components = setOf("application", "activity", "activity-alias", "service", "receiver", "provider")
    private val classAttributes = setOf("name", "targetActivity", "backupAgent", "manageSpaceActivity", "parentActivityName")
    private val permissionAttributes = setOf("permission", "readPermission", "writePermission", "permissionGroup")

    fun clone(input: File, output: File, label: String): String {
        val unsigned = File(input.parentFile, "unsigned.apk")
        val newPackage: String
        ApkModule.loadApkFile(input).use { module ->
            val manifest = module.androidManifest
            val old = manifest.packageName
            newPackage = "$old.clone"
            fun rename(v: String) = if (v.startsWith("$old.")) newPackage + v.substring(old.length) else "$newPackage.$v"

            val all = mutableListOf<ResXmlElement>()
            fun walk(e: ResXmlElement) { all.add(e); for (child in e.getElements()) walk(child) }
            val root = manifest.documentElement
            walk(root)

            val permissions = all.filter { it.name.startsWith("permission") }
                .flatMap { it.getAttributes().asSequence().filter { a -> a.name == "name" }.toList() }
                .mapNotNull { it.valueAsString }.associateWith(::rename)

            for (element in all) for (attr in element.getAttributes().asSequence().toList()) {
                val value = attr.valueAsString ?: continue
                val isComponent = element.name in components
                when {
                    isComponent && attr.name in classAttributes ->
                        if (value.startsWith(".")) attr.valueAsString = old + value
                        else if ('.' !in value) attr.valueAsString = "$old.$value"
                    element.name == "provider" && attr.name == "authorities" ->
                        attr.valueAsString = value.split(";").joinToString(";", transform = ::rename)
                    attr.name in permissionAttributes || (attr.name == "name" && "permission" in element.name) ->
                        permissions[value]?.let { attr.valueAsString = it }
                }
            }
            root.getAttributes().asSequence().filter { it.name == "sharedUserId" }.toList().forEach { root.removeAttribute(it) }
            manifest.packageName = newPackage
            module.tableBlock?.pickOne()?.name = newPackage

            if (label.isNotEmpty()) {
                // Launcher activities may override the application label.
                all.filter { it.name == "activity" || it.name == "activity-alias" || it.name == "intent-filter" }
                    .forEach { e -> e.getAttributes().asSequence().filter { it.name == "label" }.toList().forEach { e.removeAttribute(it) } }
                manifest.applicationElement.getOrCreateAndroidAttribute("label", 0x01010001).valueAsString = label
            }
            manifest.refreshFull()
            module.writeApk(unsigned)
        }
        sign(unsigned, output)
        unsigned.delete()
        input.delete()
        return newPackage
    }

    private fun sign(input: File, output: File) {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias("cloner")) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder("cloner", KeyProperties.PURPOSE_SIGN)
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .build())
            }.generateKeyPair()
        }
        val signer = ApkSigner.SignerConfig.Builder("cloner", store.getKey("cloner", null) as PrivateKey,
            listOf(store.getCertificate("cloner") as X509Certificate)).build()
        ApkSigner.Builder(listOf(signer)).setInputApk(input).setOutputApk(output)
            .setMinSdkVersion(28).setV1SigningEnabled(false).build().sign()
    }
}
