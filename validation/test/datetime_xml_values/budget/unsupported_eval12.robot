*** Settings ***
Library    DateTime
Library    XML
Library    String
Library    Collections
*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    &{data}    Create Dictionary    x=value
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            ${x}    Evaluate    __import__("random").Random(7).choice(["value"])
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
