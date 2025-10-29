package com.github.frederikpietzko.utils

import org.slf4j.Logger
import org.slf4j.LoggerFactory
import kotlin.reflect.KClass

fun getLogger(name: String): Logger = LoggerFactory.getLogger(name)
fun getLogger(clazz: Class<*>): Logger = LoggerFactory.getLogger(clazz)
fun getLogger(clazz: KClass<*>): Logger = LoggerFactory.getLogger(clazz.java)

abstract class Logging {
    val logger = getLogger(this::class)
}