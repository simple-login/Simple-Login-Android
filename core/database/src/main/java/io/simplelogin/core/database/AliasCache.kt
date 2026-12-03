package io.simplelogin.core.database

import io.simplelogin.core.model.api.Alias

/** Caches [alias] with its mailbox links. Call inside a transaction; unchanged rows aren't rewritten. */
suspend fun SimpleLoginDatabase.cacheAlias(alias: Alias) {
    val mailboxDao = mailboxDao()
    aliasDao().upsertIfChanged(alias.toEntity())
    alias.mailboxes.forEach { mailbox -> mailboxDao.upsertLiteIfChanged(mailbox.id, mailbox.email) }
    mailboxDao.replaceLinksIfChanged(alias.id.value, alias.mailboxes.map { it.id })
}
