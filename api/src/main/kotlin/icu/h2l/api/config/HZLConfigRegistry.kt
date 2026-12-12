/*
 * This file is part of HyperZoneLogin, licensed under the GNU Affero General Public License v3.0 or later.
 *
 * Copyright (C) ksqeib (庆灵) <ksqeib@qq.com>
 * Copyright (C) contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 */

package icu.h2l.api.config

import icu.h2l.api.log.warn
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/**
 * [HZLConfig] 的集中注册表。
 *
 * 上层把不同的配置注册到不同的名称下，之后即可通过
 * `HZLConfigRegistry.get(名称)?.get(Comment id)` 访问任意配置项。
 *
 * 同时记录通过 `ConfigLoader` 实际加载过的配置文件，使
 * `/hzl config regenerate` 能覆盖所有配置，而不只是被显式注册为 [HZLConfig] 的那几个。
 */
object HZLConfigRegistry {

    private val configs = ConcurrentHashMap<String, HZLConfig<*>>()

    /** 已加载配置文件 → 再生描述（按文件 + 节点路径去重）。 */
    private val fileTargets = ConcurrentHashMap<String, FileTarget>()

    /**
     * 以 [name] 注册一个配置访问器。同名会覆盖旧实例。
     */
    fun register(name: String, config: HZLConfig<*>) {
        configs[name] = config
    }

    /**
     * 注销指定名称的配置访问器。
     *
     * @return 被移除的实例；不存在则返回 null。
     */
    fun unregister(name: String): HZLConfig<*>? = configs.remove(name)

    /**
     * 按名称获取配置访问器；不存在返回 null。
     */
    fun get(name: String): HZLConfig<*>? = configs[name]

    /**
     * 登记一个通过 `ConfigLoader` 加载的配置文件，供 [regenerateAll] 统一修复。
     *
     * @param dataDirectory 配置文件所在目录
     * @param fileName 配置文件名
     * @param nodePath 配置在文件中的节点路径；空数组表示根节点
     * @param defaults 默认配置对象（或本次实际加载出的对象），用作再生的骨架
     */
    internal fun registerFile(
        dataDirectory: Path,
        fileName: String,
        nodePath: Array<String>,
        defaults: Any,
    ) {
        val path = dataDirectory.resolve(fileName).toAbsolutePath().normalize()
        val key = buildString {
            append(path)
            nodePath.forEach { append('\u0000').append(it) }
        }
        fileTargets[key] = FileTarget(path, nodePath.toList(), defaults)
    }

    /**
     * 重新加载全部已注册配置。
     */
    fun reloadAll() {
        configs.values.forEach { it.reload() }
    }

    /**
     * 一键重新生成全部已加载的配置文件（保留旧值、删除多余键、补齐缺失默认值）。
     *
     * @return 成功重新生成的文件数量。
     */
    fun regenerateAll(): Int {
        var regenerated = 0
        fileTargets.values.groupBy { it.path }.forEach { (path, targets) ->
            runCatching {
                targets.forEach { it.regenerate() }
            }.onSuccess {
                regenerated++
            }.onFailure { throwable ->
                warn { "[HZLConfig] 重新生成配置文件 \"$path\" 失败: ${throwable.message}" }
            }
        }
        // 文件内容已被重写，刷新显式注册的访问器缓存，避免读到旧值。
        configs.values.forEach { it.reload() }
        return regenerated
    }

    private class FileTarget(
        val path: Path,
        private val nodePath: List<String>,
        private val defaults: Any,
    ) {
        fun regenerate() {
            ConfigRegenerator.regenerate(path, nodePath, defaults)
        }
    }
}
