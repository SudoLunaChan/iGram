package com.igram.app.framework

/**
 * A small Objective-C-style runtime for Android/JVM, enough for the patterns the
 * Telegram-iOS codebase relies on:
 *  - selector-based message dispatch: performSelector("doThing:", arg)
 *  - runtime method tables per instance, with swizzling (Telegram swaps UIScrollView
 *    internals this way — see ScrollPhysics)
 *  - class registry for alloc-style construction: ObjCRuntime.newInstance("ChatViewController")
 *  - KVO-lite: addObserverForKeyPath("contentOffset") { ... }
 *
 * Selectors are plain strings; argument counts are encoded by trailing colons,
 * exactly as in Objective-C (@selector(doThing:)).
 */
typealias ObjCMethod = (Array<out Any?>) -> Any?

open class ObjCObject {

    private val methods = HashMap<String, ObjCMethod>()
    private val observers = HashMap<String, MutableList<(Any?) -> Unit>>()
    private val storedValues = HashMap<String, Any?>()

    /** Register (or replace) the implementation for a selector on this instance. */
    fun addMethod(selector: String, body: ObjCMethod) {
        methods[selector] = body
    }

    /** Dynamic dispatch. Throws if no method is registered for the selector. */
    open fun performSelector(selector: String, vararg args: Any?): Any? {
        val method = methods[selector]
            ?: throw NoSuchMethodError("-[${javaClass.simpleName} $selector] : unrecognized selector sent to instance")
        return method(args)
    }

    open fun respondsToSelector(selector: String): Boolean = methods.containsKey(selector)

    /** Replaces an existing implementation (method swizzling). */
    fun swizzleMethod(selector: String, replacement: ObjCMethod): ObjCMethod? {
        val old = methods[selector]
        methods[selector] = replacement
        return old
    }

    // ---- KVO-lite ----

    fun addObserverForKeyPath(keyPath: String, block: (Any?) -> Unit) {
        observers.getOrPut(keyPath) { mutableListOf() }.add(block)
    }

    fun removeObserverForKeyPath(keyPath: String, block: (Any?) -> Unit) {
        observers[keyPath]?.remove(block)
    }

    protected fun notifyObservers(keyPath: String, value: Any?) {
        observers[keyPath]?.forEach { it(value) }
    }

    // ---- key-value coding (simple storage) ----

    fun setValue(value: Any?, key: String) {
        storedValues[key] = value
        notifyObservers(key, value)
    }

    fun valueForKey(key: String): Any? = storedValues[key]
}

object ObjCRuntime {

    private val classes = HashMap<String, () -> ObjCObject>()

    fun registerClass(name: String, factory: () -> ObjCObject) {
        classes[name] = factory
    }

    /** alloc/init equivalent: builds a fresh instance from the registry. */
    fun newInstance(className: String): ObjCObject {
        val factory = classes[className]
            ?: throw IllegalArgumentException("ObjCRuntime: unknown class '$className'")
        return factory()
    }

    fun classNames(): Set<String> = classes.keys.toSet()
}
