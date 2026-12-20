package com.kazan.keymapper.service

import kotlinx.coroutines.flow.MutableStateFlow

/** Состояние сервиса, которое показывает интерфейс. */
object Runtime {
    val serviceConnected = MutableStateFlow(false)
    val foregroundPackage = MutableStateFlow("")
    val mappingLive = MutableStateFlow(false)
    val overlayOn = MutableStateFlow(false)
    val status = MutableStateFlow("Сервис не запущен")
    val rootStatus = MutableStateFlow("Root-режим выключен")
    val rootDevices = MutableStateFlow<List<String>>(emptyList())
}
