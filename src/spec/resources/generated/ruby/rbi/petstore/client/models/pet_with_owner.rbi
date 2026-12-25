# typed: true

module Petstore::Client::Models
  class PetWithOwner < Dry::Struct
    class StatusEnum
      AVAILABLE = T.let(T.unsafe(nil), String)
      PENDING = T.let(T.unsafe(nil), String)
      SOLD = T.let(T.unsafe(nil), String)
      VALUES = T.let(T.unsafe(nil), T::Array[String])

      sig { returns(T::Array[String]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
      def self.validate!(arg0); end
    end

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

    sig { params(kwargs: T.untyped).returns(PetWithOwner) }
    def with(**kwargs); end

    sig { returns(T.nilable(Integer)) }
    attr_reader :id

    sig { returns(T.nilable(Integer)) }
    attr_reader :microchip_id

    sig { returns(String) }
    attr_reader :name

    sig { returns(T.nilable(Category)) }
    attr_reader :category

    sig { returns(T::Set[String]) }
    attr_reader :photo_urls

    sig { returns(T.nilable(T::Array[Tag])) }
    attr_reader :tags

    sig { returns(T.nilable(String)) }
    attr_reader :status

    sig { returns(T.nilable(GeoPoint)) }
    attr_reader :location

    sig { returns(T.nilable(String)) }
    attr_reader :homepage_url

    sig { returns(T.nilable(String)) }
    attr_reader :thumbnail_ref

    sig { returns(T.nilable(String)) }
    attr_reader :link_template

    sig { returns(T.nilable(String)) }
    attr_reader :owner_email

    sig { returns(T.nilable(BigDecimal)) }
    attr_reader :weight_kg

    sig { returns(T.nilable(String)) }
    attr_reader :nickname

    sig { returns(String) }
    attr_reader :owner_name
  end
end
