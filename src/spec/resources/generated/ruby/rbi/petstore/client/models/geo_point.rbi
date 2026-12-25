# typed: true

module Petstore::Client::Models
  class GeoPoint < Data
    TUPLE_TYPES = T.let(T.unsafe(nil), T::Array[String])
    OPENAPI_FORMATS = T.let(T.unsafe(nil), T::Hash[Symbol, String])

    sig { returns(Float) }
    attr_reader :item0

    sig { returns(Float) }
    attr_reader :item1

    sig { returns(String) }
    attr_reader :item2
  end
end
