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

import icu.h2l.api.util.ConfigCommentTranslatorProvider
import icu.h2l.api.util.ConfigLoader
import org.spongepowered.configurate.CommentedConfigurationNode
import org.spongepowered.configurate.ConfigurationNode
import java.nio.file.Path

/**
 * 按默认对象骨架重写配置文件：保留旧值、删除多余键、补齐缺失默认值。
 *
 * [HZLConfig] 与 [HZLConfigRegistry] 的批量再生共用这一实现。
 */
internal object ConfigRegenerator {

    /**
     * 重新生成 [path] 指向的配置文件。
     *
     * @param path 配置文件路径
     * @param nodePath 配置所在的节点路径；空列表表示文件根节点
     * @param defaults 默认配置对象，用作新树的骨架
     */
    fun regenerate(path: Path, nodePath: List<String>, defaults: Any) {
        val loader = ConfigLoader.buildLoader(path)
        val oldRoot = loader.load()
        val oldNode = oldRoot.node(*nodePath.toTypedArray())

        // 复制旧树以保留同一文件中的其他节点，随后用默认骨架替换目标节点。
        val newRoot = loader.createNode()
        newRoot.from(oldRoot)
        val newNode = newRoot.node(*nodePath.toTypedArray())
        newNode.set(defaults)
        mergeOldValues(newNode, oldNode)

        (newRoot as? CommentedConfigurationNode)?.let { commented ->
            ConfigCommentTranslatorProvider.getOrNull()?.let { translator ->
                ConfigLoader.translateNodeComments(commented, translator)
            }
        }

        loader.save(newRoot)
    }

    /** 把旧节点的值合并进目标节点：仍存在的键保留旧值，多余键跳过（目标树已含缺失键的默认值）。 */
    private fun mergeOldValues(target: ConfigurationNode, old: ConfigurationNode) {
        if (!target.isMap || !old.isMap) return
        old.childrenMap().forEach { (key, oldChild) ->
            val targetChild = target.node(key.toString())
            if (targetChild.virtual()) return@forEach
            if (oldChild.isMap && targetChild.isMap) {
                mergeOldValues(targetChild, oldChild)
            } else {
                oldChild.raw()?.let { targetChild.set(it) }
            }
        }
    }
}
