package com.wmods.wppenhacer.xposed.core

/** The settings that stop working when a feature of [FeatureRegistry] cannot be loaded. */
object FeatureSettings {
    /** Keys of the settings by the class name of the feature. Helpers without a setting are absent. */
    val byFeature: Map<String, List<String>> = mapOf(
        "ShowEditMessage" to listOf("antieditmessages"),
        "AntiRevoke" to listOf("antirevoke", "antirevokestatus", "toastdeleted"),
        "CustomToolbar" to listOf("shownamehome", "showbiohome", "typearchive"),
        "CustomView" to listOf("css_theme", "folder_theme", "custom_filters", "change_dpi"),
        "SeenTick" to listOf("seentick", "blueonreply"),
        "BubbleColors" to listOf("bubble_color", "bubble_left", "bubble_right"),
        "CallPrivacy" to listOf("call_privacy", "call_type", "call_block_contacts", "call_white_contacts"),
        "CustomThemeV2" to listOf(
            "changecolor", "primary_color", "text_color", "background_color", "wallpaper"
        ),
        "FloatingBottomBar" to listOf("floating_bottom_bar"),
        "IosStyle" to listOf("ios_style"),
        "NativeFloatingNavigation" to listOf("native_floating_navigation"),
        "ChatLimit" to listOf("antidisappearing", "revokeallmessages", "removeseemore"),
        "SeparateGroup" to listOf("separategroups", "separatebusiness"),
        "ShowOnline" to listOf("dotonline", "showonlinetext"),
        "DndMode" to listOf("show_dndmode"),
        "FreezeLastSeen" to listOf("freezelastseen", "ghostmode"),
        "TypingPrivacy" to listOf("ghostmode_t", "ghostmode_r"),
        "HideChat" to listOf("typearchive"),
        "HideSeen" to listOf(
            "hideread", "hideread_group", "hidereceipt", "hidereceipt_unknown",
            "hidestatusview", "hideaudioseen", "hideonceseen", "ghostmode"
        ),
        "HideSeenView" to listOf("hide_seen_view"),
        "TagMessage" to listOf("hidetag", "broadcast_tag"),
        "HideTabs" to listOf("hidetabs", "bottom_bar_mode"),
        "IGStatus" to listOf("igstatus", "native_igstatus"),
        "MediaQuality" to listOf(
            "imagequality", "videoquality", "video_limit_size", "video_real_resolution",
            "video_maxfps"
        ),
        "NewChat" to listOf("newchat"),
        "Others" to listOf(
            "metaai", "always_online", "doubletap2like", "disable_ads", "chatfilter",
            "filterseen", "status_style", "oldstatus", "configui_mode", "floatingmenu",
            "filter_items", "menuwicon", "showonline", "call_info",
            "stamp_copied_message", "autonext_status", "audio_type", "animation_list",
            "animation_emojis", "disable_sensor_proximity", "proximity_audios",
            "disable_profile_status", "disable_document_scanner",
            "disable_swipe_up_in_group", "disable_expiration"
        ),
        "PinnedLimit" to listOf("pinnedlimit"),
        "CustomTime" to listOf("segundos", "ampm", "time_pattern", "text_in_hour"),
        "ShareLimit" to listOf("removeforwardlimit"),
        "StatusDownload" to listOf("downloadstatus"),
        "ViewOnce" to listOf("viewonce"),
        "CallType" to listOf("calltype"),
        "MediaPreview" to listOf("media_preview"),
        "FilterGroups" to listOf("filtergroups"),
        "Tasker" to listOf("tasker"),
        "DeletedMessageCapture" to listOf("deleted_message_capture"),
        "DeletedBackupViewer" to listOf("deleted_message_capture"),
        "DownloadViewOnce" to listOf("downloadviewonce"),
        "Channels" to listOf("channels", "removechannel_rec"),
        "TickReceiptInfo" to listOf("tick_receipt_info"),
        "GroupAdmin" to listOf("admin_grp"),
        "Stickers" to listOf("alertsticker", "remove_sticker_white_outline"),
        "CopyStatus" to listOf("copystatus"),
        "CopySelectionMessage" to listOf("copy_selection_message"),
        "TextStatusComposer" to listOf("statuscomposer"),
        "ToastViewer" to listOf("toast_viewed_message", "toast_viewed_status"),
        "MenuHome" to listOf(
            "home_buttons_layout", "open_wae", "restartbutton", "show_dndmode",
            "show_freezeLastSeen", "ghostmode"
        ),
        "CustomPrivacy" to listOf("custom_privacy_type"),
        "AudioTranscript" to listOf("audio_transcription", "auto_transcription"),
        "GoogleTranslate" to listOf("google_translate"),
        "ContactVerify" to listOf("verify_blocked_contact"),
        "LockedChatsEnhancer" to listOf("lockedchats_enhancer"),
        "CallRecording" to listOf("call_recording_enable"),
        "BackupRestore" to listOf("force_restore_backup_feature"),
        "JumpFirstMessage" to listOf("jump_first_message_mode"),
        "DefaultEmoji" to listOf("disable_defemojis", "force_disable_emojis"),
        "AudioSpeedControl" to listOf("audio_speed_control", "voicenote_speed"),
        "VoiceNoteQuality" to listOf("voice_note_high_quality", "voice_note_noise_level"),
        "VideoNoteDownloader" to listOf("downloadvideonote"),
        "StatusExpirationTime" to listOf("status_expiration_time"),
        "CaptureDevice" to listOf("capture_device"),
        "VoiceDictation" to listOf("voice_dictation"),
        "ParallelDownload" to listOf("parallel_download")
    )
}
