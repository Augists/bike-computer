package com.augists.bikecomputer.core.route

/**
 * 路线返程翻转：将航点序列逆序并生成清晰命名，
 * Route 构造器会自动按新方向重新计算总爬升与累计距离。
 */
object RouteReverser {

    private const val SUFFIX = "（返程）"

    fun reverse(route: Route): Route {
        val newName = if (route.name.endsWith(SUFFIX)) {
            route.name.removeSuffix(SUFFIX).ifBlank { "返程路线" }
        } else {
            "${route.name}$SUFFIX"
        }
        return Route(
            id = java.util.UUID.randomUUID().toString(),
            name = newName,
            points = route.points.asReversed(),
        )
    }
}
