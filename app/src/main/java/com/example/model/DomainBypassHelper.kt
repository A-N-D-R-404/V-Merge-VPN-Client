package com.example.model

import java.net.IDN
import java.util.Locale

data class DomainPreset(
    val id: String,
    val displayName: String,
    val primaryDomain: String,
    val relatedDomains: List<String>,
    val aliases: List<String> = emptyList()
) {
    val allDomains: List<String>
        get() = (listOf(primaryDomain) + relatedDomains).distinct()
}

data class DomainSuggestionMatch(
    val preset: DomainPreset,
    val missingDomains: List<String>
)

object DomainBypassHelper {

    private val SCHEME_PREFIX_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://""")
    private val XRAY_PREFIX_REGEX = Regex("""^(?:domain|full|regexp|keyword):""", RegexOption.IGNORE_CASE)
    private val IPV4_REGEX = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")
    private val LABEL_REGEX = Regex("""^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$""")
    private val TLD_REGEX = Regex("""^(?:[a-z]{2,63}|xn--[a-z0-9-]{2,59})$""")

    val PRESETS: List<DomainPreset> = listOf(
        DomainPreset(
            id = "youtube",
            displayName = "YouTube",
            primaryDomain = "youtube.com",
            relatedDomains = listOf(
                "googlevideo.com",
                "ytimg.com",
                "youtubei.googleapis.com",
                "youtu.be",
                "ggpht.com",
                "youtube-nocookie.com"
            ),
            aliases = listOf("yt", "ютуб")
        ),
        DomainPreset(
            id = "google",
            displayName = "Google",
            primaryDomain = "google.com",
            relatedDomains = listOf(
                "googleapis.com",
                "gstatic.com",
                "googleusercontent.com",
                "googledrive.com",
                "google.ru",
                "goo.gl"
            ),
            aliases = listOf("gmail", "гугл")
        ),
        DomainPreset(
            id = "telegram",
            displayName = "Telegram",
            primaryDomain = "telegram.org",
            relatedDomains = listOf(
                "t.me",
                "telegram.me",
                "telesco.pe",
                "tdesktop.com",
                "tx.me"
            ),
            aliases = listOf("tg", "телеграм", "тг")
        ),
        DomainPreset(
            id = "discord",
            displayName = "Discord",
            primaryDomain = "discord.com",
            relatedDomains = listOf(
                "discord.gg",
                "discordapp.com",
                "discordapp.net",
                "discord.media",
                "discord.gift",
                "discordstatus.com"
            ),
            aliases = listOf("дискорд")
        ),
        DomainPreset(
            id = "instagram",
            displayName = "Instagram",
            primaryDomain = "instagram.com",
            relatedDomains = listOf(
                "cdninstagram.com",
                "instagr.am",
                "fbcdn.net",
                "ig.me"
            ),
            aliases = listOf("insta", "инста", "инстаграм")
        ),
        DomainPreset(
            id = "facebook",
            displayName = "Facebook",
            primaryDomain = "facebook.com",
            relatedDomains = listOf(
                "fb.com",
                "fb.me",
                "fbcdn.net",
                "fbsbx.com",
                "messenger.com"
            ),
            aliases = listOf("meta", "фейсбук")
        ),
        DomainPreset(
            id = "whatsapp",
            displayName = "WhatsApp",
            primaryDomain = "whatsapp.com",
            relatedDomains = listOf(
                "whatsapp.net",
                "wa.me"
            ),
            aliases = listOf("ватсап")
        ),
        DomainPreset(
            id = "tiktok",
            displayName = "TikTok",
            primaryDomain = "tiktok.com",
            relatedDomains = listOf(
                "tiktokcdn.com",
                "tiktokv.com",
                "byteoversea.com",
                "ibytedtos.com",
                "muscdn.com"
            ),
            aliases = listOf("тикток")
        ),
        DomainPreset(
            id = "spotify",
            displayName = "Spotify",
            primaryDomain = "spotify.com",
            relatedDomains = listOf(
                "scdn.co",
                "spotifycdn.com",
                "spotifycdn.net",
                "spoti.fi"
            ),
            aliases = listOf("спотифай")
        ),
        DomainPreset(
            id = "twitch",
            displayName = "Twitch",
            primaryDomain = "twitch.tv",
            relatedDomains = listOf(
                "jtvnw.net",
                "twitchcdn.net",
                "ttvnw.net",
                "twitch.tech"
            ),
            aliases = listOf("твич")
        ),
        DomainPreset(
            id = "netflix",
            displayName = "Netflix",
            primaryDomain = "netflix.com",
            relatedDomains = listOf(
                "nflxvideo.net",
                "nflxext.com",
                "nflximg.net",
                "nflxso.net",
                "fast.com"
            ),
            aliases = listOf("нетфликс")
        ),
        DomainPreset(
            id = "twitter",
            displayName = "X / Twitter",
            primaryDomain = "x.com",
            relatedDomains = listOf(
                "twitter.com",
                "twimg.com",
                "t.co",
                "tweetdeck.com"
            ),
            aliases = listOf("twitter", "твиттер")
        ),
        DomainPreset(
            id = "reddit",
            displayName = "Reddit",
            primaryDomain = "reddit.com",
            relatedDomains = listOf(
                "redd.it",
                "redditmedia.com",
                "redditstatic.com",
                "redditinc.com"
            ),
            aliases = listOf("реддит")
        ),
        DomainPreset(
            id = "github",
            displayName = "GitHub",
            primaryDomain = "github.com",
            relatedDomains = listOf(
                "githubusercontent.com",
                "githubassets.com",
                "github.io",
                "ghcr.io"
            ),
            aliases = listOf("гитхаб")
        ),
        DomainPreset(
            id = "openai",
            displayName = "ChatGPT / OpenAI",
            primaryDomain = "chatgpt.com",
            relatedDomains = listOf(
                "openai.com",
                "oaistatic.com",
                "oaiusercontent.com"
            ),
            aliases = listOf("gpt", "чатгпт")
        ),
        DomainPreset(
            id = "claude",
            displayName = "Claude",
            primaryDomain = "claude.ai",
            relatedDomains = listOf(
                "anthropic.com",
                "claude.com"
            ),
            aliases = listOf("anthropic", "клод")
        ),
        DomainPreset(
            id = "steam",
            displayName = "Steam",
            primaryDomain = "steampowered.com",
            relatedDomains = listOf(
                "steamcommunity.com",
                "steamstatic.com",
                "steamcontent.com",
                "steamserver.net",
                "steam-chat.com"
            ),
            aliases = listOf("стим")
        ),
        DomainPreset(
            id = "epicgames",
            displayName = "Epic Games",
            primaryDomain = "epicgames.com",
            relatedDomains = listOf(
                "unrealengine.com",
                "epicgames.dev",
                "fortnite.com"
            ),
            aliases = listOf("epic", "эпик")
        ),
        DomainPreset(
            id = "riot",
            displayName = "Riot Games",
            primaryDomain = "riotgames.com",
            relatedDomains = listOf(
                "leagueoflegends.com",
                "playvalorant.com",
                "riotcdn.net",
                "pvp.net"
            ),
            aliases = listOf("valorant", "lol")
        ),
        DomainPreset(
            id = "roblox",
            displayName = "Roblox",
            primaryDomain = "roblox.com",
            relatedDomains = listOf(
                "rbxcdn.com",
                "robloxlabs.com"
            ),
            aliases = listOf("роблокс")
        ),
        DomainPreset(
            id = "apple",
            displayName = "Apple / iCloud",
            primaryDomain = "apple.com",
            relatedDomains = listOf(
                "icloud.com",
                "mzstatic.com",
                "cdn-apple.com",
                "aaplimg.com"
            ),
            aliases = listOf("icloud", "эппл")
        ),
        DomainPreset(
            id = "microsoft",
            displayName = "Microsoft",
            primaryDomain = "microsoft.com",
            relatedDomains = listOf(
                "live.com",
                "office.com",
                "windows.net",
                "msftconnecttest.com",
                "xboxlive.com",
                "onedrive.com"
            ),
            aliases = listOf("xbox", "майкрософт")
        ),
        DomainPreset(
            id = "playstation",
            displayName = "PlayStation",
            primaryDomain = "playstation.com",
            relatedDomains = listOf(
                "playstation.net",
                "sonyentertainmentnetwork.com",
                "dl.playstation.net"
            ),
            aliases = listOf("psn", "sony")
        ),
        DomainPreset(
            id = "amazon",
            displayName = "Amazon / Prime",
            primaryDomain = "amazon.com",
            relatedDomains = listOf(
                "primevideo.com",
                "media-amazon.com",
                "ssl-images-amazon.com",
                "a2z.com"
            ),
            aliases = listOf("prime", "амазон")
        ),
        DomainPreset(
            id = "zoom",
            displayName = "Zoom",
            primaryDomain = "zoom.us",
            relatedDomains = listOf(
                "zoom.com",
                "zoomcdn.com",
                "zoomgov.com"
            ),
            aliases = listOf("зум")
        ),
        DomainPreset(
            id = "notion",
            displayName = "Notion",
            primaryDomain = "notion.so",
            relatedDomains = listOf(
                "notion.site",
                "notion-static.com",
                "notion.new"
            )
        ),
        DomainPreset(
            id = "wikipedia",
            displayName = "Wikipedia",
            primaryDomain = "wikipedia.org",
            relatedDomains = listOf(
                "wikimedia.org",
                "wiktionary.org",
                "wikidata.org"
            ),
            aliases = listOf("wiki", "википедия")
        ),
        DomainPreset(
            id = "dropbox",
            displayName = "Dropbox",
            primaryDomain = "dropbox.com",
            relatedDomains = listOf(
                "dropboxusercontent.com",
                "dropboxstatic.com"
            )
        ),
        DomainPreset(
            id = "vk",
            displayName = "VK",
            primaryDomain = "vk.com",
            relatedDomains = listOf(
                "userapi.com",
                "vkuservideo.net",
                "vkuseraudio.net",
                "vk-cdn.net",
                "vk.me",
                "vkvideo.ru"
            ),
            aliases = listOf("вк", "вконтакте")
        ),
        DomainPreset(
            id = "yandex",
            displayName = "Яндекс",
            primaryDomain = "yandex.ru",
            relatedDomains = listOf(
                "ya.ru",
                "yastatic.net",
                "yandex.net",
                "yandexcloud.net",
                "yandex.com"
            ),
            aliases = listOf("yandex", "яндекс")
        ),
        DomainPreset(
            id = "kinopoisk",
            displayName = "Кинопоиск",
            primaryDomain = "kinopoisk.ru",
            relatedDomains = listOf(
                "kp.yandex.net",
                "avatars.mds.yandex.net",
                "ott.yandex.net"
            ),
            aliases = listOf("кинопоиск")
        ),
        DomainPreset(
            id = "rutube",
            displayName = "Rutube",
            primaryDomain = "rutube.ru",
            relatedDomains = listOf(
                "rutubelist.ru",
                "rtbcdn.ru"
            ),
            aliases = listOf("рутуб")
        ),
        DomainPreset(
            id = "dzen",
            displayName = "Дзен",
            primaryDomain = "dzen.ru",
            relatedDomains = listOf(
                "dzeninfra.ru",
                "zen.yandex.ru"
            ),
            aliases = listOf("дзен")
        ),
        DomainPreset(
            id = "mailru",
            displayName = "Mail.ru",
            primaryDomain = "mail.ru",
            relatedDomains = listOf(
                "imgsmail.ru",
                "attachmail.ru",
                "mycdn.me"
            ),
            aliases = listOf("почта")
        ),
        DomainPreset(
            id = "ozon",
            displayName = "Ozon",
            primaryDomain = "ozon.ru",
            relatedDomains = listOf(
                "ozone.ru",
                "ozonusercontent.com"
            ),
            aliases = listOf("озон")
        ),
        DomainPreset(
            id = "wildberries",
            displayName = "Wildberries",
            primaryDomain = "wildberries.ru",
            relatedDomains = listOf(
                "wb.ru",
                "wbbasket.ru",
                "wbstatic.net"
            ),
            aliases = listOf("wb", "вб", "вайлдберриз")
        ),
        DomainPreset(
            id = "avito",
            displayName = "Avito",
            primaryDomain = "avito.ru",
            relatedDomains = listOf(
                "avito.st",
                "avito.me"
            ),
            aliases = listOf("авито")
        ),
        DomainPreset(
            id = "sberbank",
            displayName = "Сбербанк",
            primaryDomain = "sberbank.ru",
            relatedDomains = listOf(
                "online.sberbank.ru",
                "sber.ru",
                "sberdevices.ru",
                "cdn-sber.ru"
            ),
            aliases = listOf("sber", "сбер")
        ),
        DomainPreset(
            id = "tbank",
            displayName = "Т-Банк",
            primaryDomain = "tbank.ru",
            relatedDomains = listOf(
                "tinkoff.ru",
                "cdn-tinkoff.ru",
                "t-j.ru"
            ),
            aliases = listOf("tinkoff", "тинькофф", "тбанк")
        ),
        DomainPreset(
            id = "gosuslugi",
            displayName = "Госуслуги",
            primaryDomain = "gosuslugi.ru",
            relatedDomains = listOf(
                "esia.gosuslugi.ru",
                "gu-st.ru"
            ),
            aliases = listOf("госуслуги")
        ),
        DomainPreset(
            id = "2gis",
            displayName = "2ГИС",
            primaryDomain = "2gis.ru",
            relatedDomains = listOf(
                "2gis.com",
                "api.2gis.com"
            ),
            aliases = listOf("2гис")
        )
    )

    /**
     * Normalizes user input such as `https://www.youtube.com/watch?v=abc:443` or `*.example.com`
     * into a clean lowercase ASCII domain (e.g. `youtube.com`). Returns null if invalid.
     */
    fun normalizeDomain(raw: String): String? {
        var value = raw.trim()
        if (value.isEmpty()) return null

        value = value.replace(XRAY_PREFIX_REGEX, "")
        value = value.replace(SCHEME_PREFIX_REGEX, "")
        if (value.startsWith("//")) {
            value = value.removePrefix("//")
        }

        // Strip path, query, and fragment.
        value = value
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .trim()

        // Strip optional userinfo (e.g. user:pass@host).
        if (value.contains('@')) {
            value = value.substringAfterLast('@')
        }

        // Reject IPv6 literals.
        if (value.startsWith('[') || value.count { it == ':' } > 1) return null

        // Strip optional :port.
        if (value.contains(':')) {
            val portPart = value.substringAfter(':')
            if (portPart.isEmpty() || !portPart.all { it.isDigit() }) return null
            val port = portPart.toIntOrNull() ?: return null
            if (port !in 1..65535) return null
            value = value.substringBefore(':')
        }

        // Strip leading wildcard/dot and trailing dots.
        while (value.startsWith("*.")) value = value.removePrefix("*.")
        value = value.trimStart('.').trimEnd('.').lowercase(Locale.ROOT)
        if (value.isEmpty()) return null

        // Convert internationalized domain names (e.g. кириллица.рф) to punycode ASCII.
        val ascii = runCatching { IDN.toASCII(value, IDN.ALLOW_UNASSIGNED) }.getOrNull()
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?: return null

        // Strip leading www. repeatedly if a multi-label domain remains.
        var host = ascii
        while (host.startsWith("www.") && host.removePrefix("www.").contains('.')) {
            host = host.removePrefix("www.")
        }

        if (host.length > 253 || !host.contains('.')) return null
        if (IPV4_REGEX.matches(host)) return null

        val labels = host.split('.')
        if (labels.size < 2) return null
        if (labels.any { !LABEL_REGEX.matches(it) }) return null
        if (!TLD_REGEX.matches(labels.last())) return null

        return host
    }

    /**
     * Parses a multi-domain input (comma/space/newline separated) into unique valid domains.
     */
    fun normalizeDomainsBatch(raw: String): List<String> =
        raw.split(',', ';', ' ', '\n', '\r', '\t')
            .mapNotNull(::normalizeDomain)
            .distinct()

    /**
     * Returns matching presets (and only domains not yet present in [existingDomains]).
     * Works both while typing a partial name (e.g. "you", "ютуб", "tg") and after entering a URL.
     */
    fun findSuggestions(
        rawQuery: String,
        existingDomains: Set<String>
    ): List<DomainSuggestionMatch> {
        val cleanRaw = rawQuery.trim().lowercase(Locale.ROOT)
        if (cleanRaw.length < 2) return emptyList()

        val normalizedHost = normalizeDomain(rawQuery)
        val normalizedExisting = existingDomains.map { it.lowercase(Locale.ROOT) }.toSet()

        val scored = mutableListOf<Pair<Int, DomainSuggestionMatch>>()
        for (preset in PRESETS) {
            val score = matchScore(preset, cleanRaw, normalizedHost)
            if (score <= 0) continue
            val missing = preset.allDomains.filter { it.lowercase(Locale.ROOT) !in normalizedExisting }
            if (missing.isEmpty()) continue
            scored.add(score to DomainSuggestionMatch(preset = preset, missingDomains = missing))
        }

        return scored
            .sortedByDescending { it.first }
            .take(3)
            .map { it.second }
    }

    /**
     * Finds missing related domains for already-added entries so the user can add companions in one tap.
     */
    fun findMissingRelatedForExisting(existingDomains: List<String>): List<DomainSuggestionMatch> {
        if (existingDomains.isEmpty()) return emptyList()
        val existingSet = existingDomains.map { it.lowercase(Locale.ROOT) }.toSet()
        return PRESETS.mapNotNull { preset ->
            val hasAny = preset.allDomains.any { d ->
                existingSet.any { e -> e == d || e.endsWith(".$d") }
            }
            if (!hasAny) return@mapNotNull null
            val missing = preset.allDomains.filter { it.lowercase(Locale.ROOT) !in existingSet }
            if (missing.isEmpty()) null else DomainSuggestionMatch(preset, missing)
        }
    }

    private fun matchScore(preset: DomainPreset, rawQuery: String, normalizedHost: String?): Int {
        if (normalizedHost != null) {
            if (preset.primaryDomain == normalizedHost) return 100
            if (preset.allDomains.any { it == normalizedHost || normalizedHost.endsWith(".$it") }) return 95
        }
        val queryToken = rawQuery
            .replace(SCHEME_PREFIX_REGEX, "")
            .removePrefix("www.")
            .substringBefore('/')
            .substringBefore('?')
        if (queryToken.length < 2) return 0

        if (preset.displayName.lowercase(Locale.ROOT) == queryToken) return 90
        if (preset.aliases.any { it == queryToken }) return 88
        if (preset.primaryDomain.startsWith(queryToken)) return 80
        if (preset.displayName.lowercase(Locale.ROOT).startsWith(queryToken)) return 75
        if (preset.aliases.any { it.startsWith(queryToken) }) return 70
        if (preset.relatedDomains.any { it.startsWith(queryToken) }) return 65
        if (queryToken.length >= 3 && preset.allDomains.any { it.contains(queryToken) }) return 50
        return 0
    }
}
