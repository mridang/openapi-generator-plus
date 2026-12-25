# typed: true

module Petstore::Client::Models
  class AliasContainers < Dry::Struct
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

    sig { params(kwargs: T.untyped).returns(AliasContainers) }
    def with(**kwargs); end

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :ids

    sig { returns(T.nilable(T::Set[String])) }
    attr_reader :unique_ids

    sig { returns(T.nilable(T::Hash[String, String])) }
    attr_reader :ids_by_name

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :sessions

    sig { returns(T.nilable(T::Array[T::Hash[String, T.untyped]])) }
    attr_reader :bags

    sig { returns(T.nilable(T::Hash[String, T::Hash[String, T.untyped]])) }
    attr_reader :bags_by_name

    sig { returns(T.untyped) }
    attr_reader :described_bag

    sig { returns(T.nilable(T::Array[T::Hash[String, T.untyped]])) }
    attr_reader :described_bags

    sig { returns(T.nilable(T::Array[Note])) }
    attr_reader :wrapped_notes

    sig { returns(T::Array[T::Hash[String, T.untyped]]) }
    attr_reader :bags_or_none
  end
end
