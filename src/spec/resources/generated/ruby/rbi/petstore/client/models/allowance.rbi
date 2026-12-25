# typed: true

module Petstore::Client::Models
  class Allowance < Dry::Struct
    class GradeEnum
      NUMBER_1 = T.let(T.unsafe(nil), Integer)
      NUMBER_2 = T.let(T.unsafe(nil), Integer)
      NUMBER_3 = T.let(T.unsafe(nil), Integer)
      VALUES = T.let(T.unsafe(nil), T::Array[Integer])

      sig { returns(T::Array[Integer]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(Integer)).returns(T.nilable(Integer)) }
      def self.validate!(arg0); end
    end

    class OffsetEnum
      NUMBER_MINUS_1 = T.let(T.unsafe(nil), Integer)
      NUMBER_0 = T.let(T.unsafe(nil), Integer)
      NUMBER_1 = T.let(T.unsafe(nil), Integer)
      VALUES = T.let(T.unsafe(nil), T::Array[Integer])

      sig { returns(T::Array[Integer]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(Integer)).returns(T.nilable(Integer)) }
      def self.validate!(arg0); end
    end

    class WeightEnum
      NUMBER_0_DOT_5 = T.let(T.unsafe(nil), Float)
      NUMBER_1_DOT_0 = T.let(T.unsafe(nil), Float)
      NUMBER_2_DOT_5 = T.let(T.unsafe(nil), Float)
      VALUES = T.let(T.unsafe(nil), T::Array[Float])

      sig { returns(T::Array[Float]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(Float)).returns(T.nilable(Float)) }
      def self.validate!(arg0); end
    end

    class ConfirmedEnum
      TRUE_ = T.let(T.unsafe(nil), T::Boolean)
      VALUES = T.let(T.unsafe(nil), T::Array[T::Boolean])

      sig { returns(T::Array[T::Boolean]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(T::Boolean)).returns(T.nilable(T::Boolean)) }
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

    sig { params(kwargs: T.untyped).returns(Allowance) }
    def with(**kwargs); end

    sig { returns(T.nilable(String)) }
    attr_reader :label

    sig { returns(T.nilable(Integer)) }
    attr_reader :count

    sig { returns(T.nilable(Float)) }
    attr_reader :ratio

    sig { returns(T.nilable(Integer)) }
    attr_reader :grade

    sig { returns(T.nilable(Integer)) }
    attr_reader :offset

    sig { returns(T.nilable(Float)) }
    attr_reader :weight

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :confirmed

    sig { returns(T.nilable(Integer)) }
    attr_reader :step

    sig { returns(T.nilable(BigDecimal)) }
    attr_reader :fee

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :codes

    sig { returns(T.nilable(T::Hash[String, Integer])) }
    attr_reader :limits

    sig { returns(T.nilable(AllowanceTier)) }
    attr_reader :tier

    sig { returns(T.nilable(T::Array[AllowanceTier])) }
    attr_reader :parts

    sig { returns(T.nilable(T::Array[T::Array[AllowanceTier]])) }
    attr_reader :rows

    sig { returns(T.nilable(T::Hash[String, T::Array[AllowanceTier]])) }
    attr_reader :by_group

    sig { returns(T.nilable(Reference)) }
    attr_reader :reference

    sig { returns(T.nilable(T::Hash[String, Reference])) }
    attr_reader :references_by_name

    sig { returns(T.nilable(T::Set[AllowanceBadge])) }
    attr_reader :badges
  end
end
