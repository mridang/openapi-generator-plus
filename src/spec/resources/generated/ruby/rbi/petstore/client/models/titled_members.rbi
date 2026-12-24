# typed: true

module Petstore::Client::Models
  module TitledMembers
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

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
