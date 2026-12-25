# typed: true

module Petstore::Client::Models
  class LetterRoute < Data
    TUPLE_TYPES = T.let(T.unsafe(nil), T::Array[String])
    OPENAPI_FORMATS = T.let(T.unsafe(nil), T::Hash[Symbol, String])

    sig { returns(String) }
    attr_reader :item0

    sig { returns(Integer) }
    attr_reader :item1
  end
end
