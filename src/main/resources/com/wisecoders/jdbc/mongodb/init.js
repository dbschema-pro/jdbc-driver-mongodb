var ObjectId = function( oid ) {
  return new org.bson.types.ObjectId( oid );
}

var DBRef = function( colName, oid ) {
  return new com.mongodb.DBRef( colName, oid );
}

var UUID = function( uuidStr ) {
  return java.util.UUID.fromString( uuidStr );
}

var NumberLong = function( val ) {
  return java.lang.Long.parseLong( val );
}

var NumberInt = function( val ) {
  return java.lang.Integer.parseInt( val );
}

// A string keeps every digit; a JS number would have already lost those past a double's precision.
var NumberDecimal = function( val ) {
  return org.bson.types.Decimal128.parse( String( val ) );
}

// The string is parsed as mongosh does, so a time without an offset is UTC, not the JVM's time zone.
var ISODate = function( str ) {
    if ( str === undefined ) {
        return new java.util.Date( Date.now() );
    }
    return com.wisecoders.jdbc.mongodb.IsoDateParser.parse( String( str ) );
};

var use = function(str){
    globalThis.db = client.getDatabase( String(str) );
}
