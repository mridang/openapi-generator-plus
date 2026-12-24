# typed: true

module Petstore::Client::Models
  module Model2faSettingsValueValue
    class Composite
      sig { returns(T::Array[T.untyped]) }
      attr_reader :anyof_matched_instances

      sig { params(arg0: T::Array[T.untyped]).void }
      def initialize(arg0); end

      sig { params(arg0: Symbol, args: T.untyped, blk: T.untyped).returns(T.untyped) }
      def method_missing(arg0, *args, &blk); end

      sig { params(arg0: Symbol, arg1: T::Boolean).returns(T::Boolean) }
      def respond_to_missing?(arg0, arg1 = T.unsafe(nil)); end

      sig { params(arg0: T.untyped).returns(T::Boolean) }
      def ==(arg0); end

      sig { params(arg0: T.untyped).returns(T::Boolean) }
      def eql?(arg0); end

      sig { returns(Integer) }
      def hash; end
    end

    sig { returns(T::Array[Symbol]) }
    def self.openapi_any_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.actual_instance(arg0); end

    sig { params(arg0: T.untyped).returns(T::Array[T.untyped]) }
    def self.matched_instances(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(Note)) }
    def self.as_note(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.note_variant?(arg0); end

    sig { params(arg0: Note).returns(Note) }
    def self.from_note(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(Tagged)) }
    def self.as_tagged(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.tagged_variant?(arg0); end

    sig { params(arg0: Tagged).returns(Tagged) }
    def self.from_tagged(arg0); end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end
