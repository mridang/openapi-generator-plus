# typed: true

module Petstore::Client::Models
  module LabelFilter
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(LabelMatch)) }
    def self.as_label_match(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.label_match_variant?(arg0); end

    sig { params(arg0: LabelMatch).returns(LabelMatch) }
    def self.from_label_match(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(LabelNot)) }
    def self.as_label_not(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.label_not_variant?(arg0); end

    sig { params(arg0: LabelNot).returns(LabelNot) }
    def self.from_label_not(arg0); end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end
