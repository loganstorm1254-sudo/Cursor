package app.emu.runtime

object Ids {
    const val NSObject = 0xE1000010.toInt()
    const val UIResponder = 0xE1000020.toInt()
    const val UIView = 0xE1000030.toInt()
    const val UIWindow = 0xE1000040.toInt()
    const val UIImageView = 0xE1000050.toInt()
    const val UILabel = 0xE1000060.toInt()
    const val UIColor = 0xE1000070.toInt()
    const val UIImage = 0xE1000080.toInt()
    const val UIScreen = 0xE1000090.toInt()
    const val UIApplication = 0xE10000A0.toInt()
    const val NSString = 0xE10000B0.toInt()
    const val NSTimer = 0xE10000C0.toInt()
    const val CADisplayLink = 0xE10000D0.toInt()
    const val NSRunLoop = 0xE10000E0.toInt()
    const val NSBundle = 0xE10000F0.toInt()
    const val NSArray = 0xE1000100.toInt()
    const val NSMutableArray = 0xE1000110.toInt()
    const val NSDictionary = 0xE1000120.toInt()
    const val NSMutableDictionary = 0xE1000130.toInt()
    const val NSNumber = 0xE1000140.toInt()
    const val NSFileManager = 0xE1000150.toInt()
    const val UIFont = 0xE1000160.toInt()
    const val CALayer = 0xE1000170.toInt()
    const val NSUserDefaults = 0xE1000180.toInt()
    const val NSSet = 0xE1000190.toInt()
    const val NSData = 0xE10001A0.toInt()
    const val EAGLContext = 0xE10001B0.toInt()
    const val CAEAGLLayer = 0xE10001C0.toInt()
    const val UITouch = 0xE10001D0.toInt()
    const val UIViewController = 0xE10001E0.toInt()
    const val UINavigationController = 0xE10001F0.toInt()
    const val NSNotificationCenter = 0xE1000200.toInt()
    const val NSNull = 0xE1000210.toInt()
    const val NSMutableString = 0xE1000220.toInt()
}

object Hook {
    const val MSG_SEND = 0
    const val MSG_SEND_SUPER = 1
    const val MSG_SEND_STRET = 2
    const val STORE_STRONG = 3
    const val RETAIN = 4
    const val RELEASE = 5
    const val AUTORELEASE = 6
    const val RETAIN_AUTO = 7
    const val AUTO_RETURN = 8
    const val UI_APP_MAIN = 9
    const val MALLOC = 10
    const val FREE = 11
    const val CALLOC = 12
    const val MEMCPY = 13
    const val MEMSET = 14
    const val MEMMOVE = 15
    const val STRLEN = 16
    const val STRCMP = 17
    const val STRNCPY = 18
    const val PRINTF = 19
    const val NSLOG = 20
    const val EXIT = 21
    const val STACK_FAIL = 22
    const val MEMCMP = 23
    const val GET_CLASS = 24
    const val SEL_REG = 25
    const val SEL_NAME = 26
    const val BZERO = 27
    const val DYLD_BINDER = 28
    const val MSG_SEND_SUPER2 = 29
    const val MSG_SEND_SUPER_STRET = 30
    const val MSG_SEND_SUPER2_STRET = 31
}

fun hookAddr(id: Int): Int = 0xF0000000.toInt() or (id shl 1) or 1
