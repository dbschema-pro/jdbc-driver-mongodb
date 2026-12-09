// Without an argument, oid is undefined, which GraalJS could pass to several one-argument constructors.
var ObjectId = function( oid ) {
  if ( oid === undefined ) {
    return new org.bson.types.ObjectId();
  }
  return new org.bson.types.ObjectId( oid );
}

var DBRef = function( colName, oid ) {
  return new com.mongodb.DBRef( colName, oid );
}

var UUID = function( uuidStr ) {
  return java.util.UUID.fromString( uuidStr );
}

// GraalJS passes a JS number to no String parameter, so NumberLong(5) is read through its text, as NumberLong("5") is.
var NumberLong = function( val ) {
  return java.lang.Long.valueOf( String( val ) );
}

var NumberInt = function( val ) {
  return java.lang.Integer.valueOf( String( val ) );
}

// Timestamp({t: 1, i: 2}) and the older Timestamp(1, 2) are the same value
var Timestamp = function( t, i ) {
  if ( typeof t === 'object' ) {
    return new org.bson.BsonTimestamp( t.t, t.i );
  }
  return new org.bson.BsonTimestamp( t, i );
}

var BinData = function( subtype, base64 ) {
  return new org.bson.types.Binary( subtype, java.util.Base64.getDecoder().decode( base64 ) );
}

var MinKey = function() {
  return new org.bson.types.MinKey();
}

var MaxKey = function() {
  return new org.bson.types.MaxKey();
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

// The catalog is what binds db at the start of every later statement, as the statement form `use other` does.
var use = function(str){
    client.setCatalog( String(str) );
    globalThis.db = client.getDatabase( String(str) );
}
