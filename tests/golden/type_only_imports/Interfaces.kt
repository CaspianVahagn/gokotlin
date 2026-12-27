package holders

interface Part { fun writeTo(out: StringBuilder) }
abstract class Named { abstract val buffer: StringBuilder }
