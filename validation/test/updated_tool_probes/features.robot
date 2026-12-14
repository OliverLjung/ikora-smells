*** Settings ***
Library    Collections
Library    String
*** Test Cases ***
String encode bytes decode
    ${x}    Encode String To Bytes    Target Exists    UTF-8
    ${target}    Decode Bytes To String    ${x}    UTF-8
    Run Keyword    ${target}

String get lines matching
    ${target}    Get Lines Matching Pattern    Target Exists\nOther    Target*
    Run Keyword    ${target}

String get lines regex
    ${target}    Get Lines Matching Regexp    Target Exists\nOther    ^Target.*
    Run Keyword    ${target}

String get line count loop
    ${text}    Set Variable    Target Exists\nOther
    ${target}    Get Line    ${text}    0
    Run Keyword    ${target}

String split to lines
    @{lines}    Split To Lines    Target Exists\nOther
    Run Keyword    ${lines}[0]

String regexp match
    @{matches}    Get Regexp Matches    Target Exists    Target.*
    Run Keyword    ${matches}[0]

String remove regexp
    ${target}    Remove String Using Regexp    xxxxTarget Exists    ^x+
    Run Keyword    ${target}

Collections keep dictionary keys
    &{d}    Create Dictionary    a=Target Exists    b=Other
    Keep In Dictionary    ${d}    a
    Run Keyword    ${d}[a]

Collections pop dictionary key
    &{d}    Create Dictionary    a=Target Exists
    ${target}    Pop From Dictionary    ${d}    a
    Run Keyword    ${target}

Collections get count
    @{d}    Create List    x    x
    ${i}    Get Count    ${d}    x
    @{targets}    Create List    Other    Other    Target Exists
    Run Keyword    ${targets}[${i}]

Collections combine lists
    @{a}    Create List    Other
    @{b}    Create List    Target Exists
    @{c}    Combine Lists    ${a}    ${b}
    Run Keyword    ${c}[1]

List append via method
    @{values}    Create List
    Call Method    ${values}    append    Target Exists
    Run Keyword    ${values}[0]

Set variable name constructed
    ${part}    Set Variable    TARGET
    Set Local Variable    ${${part}}    Target Exists
    Run Keyword    ${TARGET}

*** Keywords ***
Target Exists
    No Operation
Outer Return
    ${x}    Inner Return
    RETURN    ${x}
Inner Return
    RETURN    Target Exists
Return From Loop
    FOR    ${x}    IN    Target Exists
        RETURN    ${x}
    END
Return From Try
    TRY
        RETURN    Target Exists
    FINALLY
        No Operation
    END
Forward Mapping
    [Arguments]    &{mapping}
    Run Keyword    ${mapping}[item]
