# typed: true

module Petstore::Client::Models
  module SlotChoice
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(TextChoice)) }
    def self.as_text_choice(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.text_choice_variant?(arg0); end

    sig { params(arg0: TextChoice).returns(TextChoice) }
    def self.from_text_choice(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(NumberChoice)) }
    def self.as_number_choice(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.number_choice_variant?(arg0); end

    sig { params(arg0: NumberChoice).returns(NumberChoice) }
    def self.from_number_choice(arg0); end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end
