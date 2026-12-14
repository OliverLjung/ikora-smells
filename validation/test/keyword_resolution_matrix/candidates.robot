*** Settings ***
Library    Collections
Library    String
Library    XML
Library    OperatingSystem
Variables    values.py

*** Test Cases ***
String Casefold Python
    ${target}=    Evaluate    $TARGET.upper().title()
    Run Keyword    ${target}

String Split Lines
    @{parts}=    Split To Lines    Target Action
    Run Keyword    ${parts}[0]

String Get Line
    ${target}=    Get Line    Other${\n}Target Action    1
    Run Keyword    ${target}

String Replace Regexp
    ${target}=    Replace String Using Regexp    Target_Action    _    ${SPACE}
    Run Keyword    ${target}

String Capitalize Words
    ${target}=    Convert To Title Case    target action
    Run Keyword    ${target}

Dictionary Remove Returns
    &{items}=    Create Dictionary    a=Target Action
    ${target}=    Pop From Dictionary    ${items}    a
    Run Keyword    ${target}

Collection List Insert
    @{items}=    Create List    Wrong Action
    Insert Into List    ${items}    0    Target Action
    Run Keyword    ${items}[0]

Collection Combine
    @{one}=    Create List    Wrong Action
    @{two}=    Create List    Target Action
    @{both}=    Combine Lists    ${one}    ${two}
    Run Keyword    ${both}[1]

Collection Slice Negative
    @{items}=    Create List    Wrong Action    Target Action
    @{slice}=    Get Slice From List    ${items}    -1
    Run Keyword    ${slice}[0]

Collection Count Target
    @{items}=    Create List    Wrong Action    Target Action
    ${index}=    Get Index From List    ${items}    Target Action
    Run Keyword    ${items}[${index}]

Xml Tag Value
    ${element}=    Parse XML    <root><target>Target Action</target></root>
    ${target}=    Get Element Text    ${element}    target
    Run Keyword    ${target}

Xml Attribute Value
    ${element}=    Parse XML    <root name="Target Action"/>
    ${target}=    Get Element Attribute    ${element}    name
    Run Keyword    ${target}

Evaluation Base85
    ${target}=    Evaluate    __import__('base64').b85decode('RAF*wWpp4xV{~b6ZU').decode()
    Run Keyword    ${target}

Evaluate Bytes Join
    ${target}=    Evaluate    bytes([84,97,114,103,101,116,32,65,99,116,105,111,110]).decode()
    Run Keyword    ${target}

Evaluate Map Character
    ${target}=    Evaluate    ''.join(map(chr, [84,97,114,103,101,116,32,65,99,116,105,111,110]))
    Run Keyword    ${target}

Evaluate Format Map
    ${target}=    Evaluate    '{name} Action'.format_map({'name':'Target'})
    Run Keyword    ${target}

Evaluate String Slice Reverse
    ${target}=    Evaluate    'noitcA tegraT'[::-1]
    Run Keyword    ${target}

Evaluate Tuple Join
    ${target}=    Evaluate    ' '.join(('Target','Action'))
    Run Keyword    ${target}

Call Method Dict Pop
    &{items}=    Create Dictionary    key=Target Action
    ${target}=    Call Method    ${items}    pop    key
    Run Keyword    ${target}

Call Method List Pop
    @{items}=    Create List    Target Action
    ${target}=    Call Method    ${items}    pop
    Run Keyword    ${target}

Call Method Partition
    ${parts}=    Call Method    x:Target Action    partition    :
    Run Keyword    ${parts}[2]

Run Keyword Return Try
    TRY
        ${target}=    Run Keyword    Return Target
        Run Keyword    ${target}
    FINALLY
        No Operation
    END

Set Suite Variable From Keyword
    Set Fixture Target
    Run Keyword    ${fixture_target}

Set Test Variable In Finally
    TRY
        No Operation
    FINALLY
        Set Test Variable    ${fixture_target}    Target Action
    END
    Run Keyword    ${fixture_target}

Nested Variables File
    Run Keyword    ${DATA}[outer][inner]

Key Variable File
    ${key}=    Set Variable    inner
    Run Keyword    ${DATA}[outer][${key}]

For In Enumerate Slice
    FOR    ${idx}    ${target}    IN ENUMERATE    @{ITEMS}[1:]
        Run Keyword    ${target}
    END

For In Zip Fill
    @{a}=    Create List    Target Action
    @{b}=    Create List    one    two
    FOR    ${target}    ${number}    IN ZIP    ${a}    ${b}    mode=LONGEST    fill=Target Action
        Run Keyword    ${target}
    END

Error Status Message
    ${status}    ${message}=    Run Keyword And Ignore Error    Fail    Target Action
    Should Be Equal    ${status}    FAIL
    Run Keyword    ${message}

Try Except Message
    TRY
        Fail    Target Action
    EXCEPT    AS    ${message}
        Run Keyword    ${message}
    END

*** Keywords ***
Target Action
    No Operation
Wrong Action
    Fail    Wrong target selected
Return Target
    RETURN    Target Action
Set Fixture Target
    Set Suite Variable    ${fixture_target}    Target Action

