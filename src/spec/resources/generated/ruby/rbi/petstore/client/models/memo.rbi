# typed: true

module Petstore::Client::Models
  class Memo < Dry::Struct
    ATTRIBUTE_MAP = T.let(T.unsafe(nil), T::Hash[Symbol, String])
    JSON_KEY_MAP = T.let(T.unsafe(nil), T::Hash[String, Symbol])
    OPENAPI_TYPES = T.let(T.unsafe(nil), T::Hash[Symbol, String])
    OPENAPI_FORMATS = T.let(T.unsafe(nil), T::Hash[Symbol, String])
    REQUIRED_NULLABLE = T.let(T.unsafe(nil), T::Hash[Symbol, T::Boolean])
    PASSWORD_ATTRIBUTES = T.let(T.unsafe(nil), T::Hash[Symbol, T::Boolean])

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end

    sig { params(kwargs: T.untyped).returns(Memo) }
    def with(**kwargs); end

    sig { returns(String) }
    attr_reader :memo_id

    sig { returns(T.nilable(String)) }
    attr_reader :text

    sig { returns(T.nilable(PackageRoots)) }
    attr_reader :roots

    sig { returns(T.nilable(Quota)) }
    attr_reader :quota
  end
end
