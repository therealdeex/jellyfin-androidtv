package org.jellyfin.androidtv.fork

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldNotContain
import java.io.File

class BackupRulesTests : FunSpec({
	// authentication_store.json holds access tokens, which must not end up in cloud backups or device transfers
	listOf("backup_rules.xml", "backup_content.xml").forEach { name ->
		test("$name does not back up the authentication store") {
			File("src/main/res/xml/$name").readText() shouldNotContain "authentication_store.json"
		}
	}
})
