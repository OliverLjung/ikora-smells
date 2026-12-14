*** Settings ***
Library          Collections
Library          String
Library          OperatingSystem
Library          DateTime
Library          stub_lib.py

*** Variables ***
@{LIST}    x    y
&{DICT}    k=v

*** Test Cases ***
K01 Name Kept After Should Not Contain
    ${name}    Set Variable    Step Red
    Should Not Contain    abc    x
    Run Keyword    ${name}

L01 Loop Item Kept After Should Not Contain
    FOR    ${color}    IN    Red    Blue
        Should Not Contain    abc    x
        Run Keyword    Step ${color}
    END

K02 Name Kept After Should Not Be Equal
    ${name}    Set Variable    Step Red
    Should Not Be Equal    a    b
    Run Keyword    ${name}

L02 Loop Item Kept After Should Not Be Equal
    FOR    ${color}    IN    Red    Blue
        Should Not Be Equal    a    b
        Run Keyword    Step ${color}
    END

K03 Name Kept After Should Be True
    ${name}    Set Variable    Step Red
    Should Be True    ${True}
    Run Keyword    ${name}

L03 Loop Item Kept After Should Be True
    FOR    ${color}    IN    Red    Blue
        Should Be True    ${True}
        Run Keyword    Step ${color}
    END

K04 Name Kept After Should Not Be Empty
    ${name}    Set Variable    Step Red
    Should Not Be Empty    abc
    Run Keyword    ${name}

L04 Loop Item Kept After Should Not Be Empty
    FOR    ${color}    IN    Red    Blue
        Should Not Be Empty    abc
        Run Keyword    Step ${color}
    END

K05 Name Kept After Should Be Empty
    ${name}    Set Variable    Step Red
    Should Be Empty    ${EMPTY}
    Run Keyword    ${name}

L05 Loop Item Kept After Should Be Empty
    FOR    ${color}    IN    Red    Blue
        Should Be Empty    ${EMPTY}
        Run Keyword    Step ${color}
    END

K06 Name Kept After Should Match
    ${name}    Set Variable    Step Red
    Should Match    abc    a*
    Run Keyword    ${name}

L06 Loop Item Kept After Should Match
    FOR    ${color}    IN    Red    Blue
        Should Match    abc    a*
        Run Keyword    Step ${color}
    END

K07 Name Kept After Should Start With
    ${name}    Set Variable    Step Red
    Should Start With    abc    a
    Run Keyword    ${name}

L07 Loop Item Kept After Should Start With
    FOR    ${color}    IN    Red    Blue
        Should Start With    abc    a
        Run Keyword    Step ${color}
    END

K08 Name Kept After Should End With
    ${name}    Set Variable    Step Red
    Should End With    abc    c
    Run Keyword    ${name}

L08 Loop Item Kept After Should End With
    FOR    ${color}    IN    Red    Blue
        Should End With    abc    c
        Run Keyword    Step ${color}
    END

K09 Name Kept After Should Contain Any
    ${name}    Set Variable    Step Red
    Should Contain Any    abc    a    z
    Run Keyword    ${name}

L09 Loop Item Kept After Should Contain Any
    FOR    ${color}    IN    Red    Blue
        Should Contain Any    abc    a    z
        Run Keyword    Step ${color}
    END

K10 Name Kept After Should Not Contain Any
    ${name}    Set Variable    Step Red
    Should Not Contain Any    abc    x    y
    Run Keyword    ${name}

L10 Loop Item Kept After Should Not Contain Any
    FOR    ${color}    IN    Red    Blue
        Should Not Contain Any    abc    x    y
        Run Keyword    Step ${color}
    END

K11 Name Kept After Length Should Be
    ${name}    Set Variable    Step Red
    Length Should Be    abc    3
    Run Keyword    ${name}

L11 Loop Item Kept After Length Should Be
    FOR    ${color}    IN    Red    Blue
        Length Should Be    abc    3
        Run Keyword    Step ${color}
    END

K12 Name Kept After Should Be Equal As Strings
    ${name}    Set Variable    Step Red
    Should Be Equal As Strings    1    1
    Run Keyword    ${name}

L12 Loop Item Kept After Should Be Equal As Strings
    FOR    ${color}    IN    Red    Blue
        Should Be Equal As Strings    1    1
        Run Keyword    Step ${color}
    END

K13 Name Kept After Should Be Equal As Integers
    ${name}    Set Variable    Step Red
    Should Be Equal As Integers    1    1
    Run Keyword    ${name}

L13 Loop Item Kept After Should Be Equal As Integers
    FOR    ${color}    IN    Red    Blue
        Should Be Equal As Integers    1    1
        Run Keyword    Step ${color}
    END

K14 Name Kept After Should Be Equal
    ${name}    Set Variable    Step Red
    Should Be Equal    a    a
    Run Keyword    ${name}

L14 Loop Item Kept After Should Be Equal
    FOR    ${color}    IN    Red    Blue
        Should Be Equal    a    a
        Run Keyword    Step ${color}
    END

K15 Name Kept After Should Contain
    ${name}    Set Variable    Step Red
    Should Contain    abc    b
    Run Keyword    ${name}

L15 Loop Item Kept After Should Contain
    FOR    ${color}    IN    Red    Blue
        Should Contain    abc    b
        Run Keyword    Step ${color}
    END

K16 Name Kept After Should Not Match
    ${name}    Set Variable    Step Red
    Should Not Match    abc    z*
    Run Keyword    ${name}

L16 Loop Item Kept After Should Not Match
    FOR    ${color}    IN    Red    Blue
        Should Not Match    abc    z*
        Run Keyword    Step ${color}
    END

K17 Name Kept After Should Be Equal As Numbers
    ${name}    Set Variable    Step Red
    Should Be Equal As Numbers    1    1.0
    Run Keyword    ${name}

L17 Loop Item Kept After Should Be Equal As Numbers
    FOR    ${color}    IN    Red    Blue
        Should Be Equal As Numbers    1    1.0
        Run Keyword    Step ${color}
    END

K18 Name Kept After Convert To String
    ${name}    Set Variable    Step Red
    ${v}    Convert To String    1
    Run Keyword    ${name}

L18 Loop Item Kept After Convert To String
    FOR    ${color}    IN    Red    Blue
        ${v}    Convert To String    1
        Run Keyword    Step ${color}
    END

K19 Name Kept After Convert To Integer
    ${name}    Set Variable    Step Red
    ${v}    Convert To Integer    1
    Run Keyword    ${name}

L19 Loop Item Kept After Convert To Integer
    FOR    ${color}    IN    Red    Blue
        ${v}    Convert To Integer    1
        Run Keyword    Step ${color}
    END

K20 Name Kept After Convert To Number
    ${name}    Set Variable    Step Red
    ${v}    Convert To Number    1
    Run Keyword    ${name}

L20 Loop Item Kept After Convert To Number
    FOR    ${color}    IN    Red    Blue
        ${v}    Convert To Number    1
        Run Keyword    Step ${color}
    END

K21 Name Kept After Convert To Boolean
    ${name}    Set Variable    Step Red
    ${v}    Convert To Boolean    True
    Run Keyword    ${name}

L21 Loop Item Kept After Convert To Boolean
    FOR    ${color}    IN    Red    Blue
        ${v}    Convert To Boolean    True
        Run Keyword    Step ${color}
    END

K22 Name Kept After Get Count
    ${name}    Set Variable    Step Red
    ${v}    Get Count    abc    a
    Run Keyword    ${name}

L22 Loop Item Kept After Get Count
    FOR    ${color}    IN    Red    Blue
        ${v}    Get Count    abc    a
        Run Keyword    Step ${color}
    END

K23 Name Kept After Get Length
    ${name}    Set Variable    Step Red
    ${v}    Get Length    abc
    Run Keyword    ${name}

L23 Loop Item Kept After Get Length
    FOR    ${color}    IN    Red    Blue
        ${v}    Get Length    abc
        Run Keyword    Step ${color}
    END

K24 Name Kept After Sleep
    ${name}    Set Variable    Step Red
    Sleep    0s
    Run Keyword    ${name}

L24 Loop Item Kept After Sleep
    FOR    ${color}    IN    Red    Blue
        Sleep    0s
        Run Keyword    Step ${color}
    END

K25 Name Kept After Comment
    ${name}    Set Variable    Step Red
    Comment    nothing
    Run Keyword    ${name}

L25 Loop Item Kept After Comment
    FOR    ${color}    IN    Red    Blue
        Comment    nothing
        Run Keyword    Step ${color}
    END

K26 Name Kept After Log Many
    ${name}    Set Variable    Step Red
    Log Many    a    b
    Run Keyword    ${name}

L26 Loop Item Kept After Log Many
    FOR    ${color}    IN    Red    Blue
        Log Many    a    b
        Run Keyword    Step ${color}
    END

K27 Name Kept After Get Time
    ${name}    Set Variable    Step Red
    ${v}    Get Time
    Run Keyword    ${name}

L27 Loop Item Kept After Get Time
    FOR    ${color}    IN    Red    Blue
        ${v}    Get Time
        Run Keyword    Step ${color}
    END

K28 Name Kept After Keyword Should Exist
    ${name}    Set Variable    Step Red
    Keyword Should Exist    Step Red
    Run Keyword    ${name}

L28 Loop Item Kept After Keyword Should Exist
    FOR    ${color}    IN    Red    Blue
        Keyword Should Exist    Step Red
        Run Keyword    Step ${color}
    END

K29 Name Kept After Variable Should Exist
    ${name}    Set Variable    Step Red
    Variable Should Exist    ${name}
    Run Keyword    ${name}

L29 Loop Item Kept After Variable Should Exist
    FOR    ${color}    IN    Red    Blue
        Variable Should Exist    ${name}
        Run Keyword    Step ${color}
    END

K30 Name Kept After Run Keyword And Expect Error
    ${name}    Set Variable    Step Red
    Run Keyword And Expect Error    *    Fail    expected
    Run Keyword    ${name}

L30 Loop Item Kept After Run Keyword And Expect Error
    FOR    ${color}    IN    Red    Blue
        Run Keyword And Expect Error    *    Fail    expected
        Run Keyword    Step ${color}
    END

K31 Name Kept After Run Keyword And Continue On Failure
    ${name}    Set Variable    Step Red
    Run Keyword And Continue On Failure    Log    a
    Run Keyword    ${name}

L31 Loop Item Kept After Run Keyword And Continue On Failure
    FOR    ${color}    IN    Red    Blue
        Run Keyword And Continue On Failure    Log    a
        Run Keyword    Step ${color}
    END

K32 Name Kept After Run Keyword And Warn On Failure
    ${name}    Set Variable    Step Red
    Run Keyword And Warn On Failure    Log    a
    Run Keyword    ${name}

L32 Loop Item Kept After Run Keyword And Warn On Failure
    FOR    ${color}    IN    Red    Blue
        Run Keyword And Warn On Failure    Log    a
        Run Keyword    Step ${color}
    END

K33 Name Kept After Repeat Keyword
    ${name}    Set Variable    Step Red
    Repeat Keyword    1    Log    a
    Run Keyword    ${name}

L33 Loop Item Kept After Repeat Keyword
    FOR    ${color}    IN    Red    Blue
        Repeat Keyword    1    Log    a
        Run Keyword    Step ${color}
    END

K34 Name Kept After Replace Variables
    ${name}    Set Variable    Step Red
    ${v}    Replace Variables    abc
    Run Keyword    ${name}

L34 Loop Item Kept After Replace Variables
    FOR    ${color}    IN    Red    Blue
        ${v}    Replace Variables    abc
        Run Keyword    Step ${color}
    END

K35 Name Kept After Set Variable If
    ${name}    Set Variable    Step Red
    ${v}    Set Variable If    ${True}    a    b
    Run Keyword    ${name}

L35 Loop Item Kept After Set Variable If
    FOR    ${color}    IN    Red    Blue
        ${v}    Set Variable If    ${True}    a    b
        Run Keyword    Step ${color}
    END

K36 Name Kept After Create Dictionary
    ${name}    Set Variable    Step Red
    ${v}    Create Dictionary    a=1
    Run Keyword    ${name}

L36 Loop Item Kept After Create Dictionary
    FOR    ${color}    IN    Red    Blue
        ${v}    Create Dictionary    a=1
        Run Keyword    Step ${color}
    END

K37 Name Kept After Evaluate
    ${name}    Set Variable    Step Red
    ${v}    Evaluate    1 + 1
    Run Keyword    ${name}

L37 Loop Item Kept After Evaluate
    FOR    ${color}    IN    Red    Blue
        ${v}    Evaluate    1 + 1
        Run Keyword    Step ${color}
    END

K38 Name Kept After Set Log Level
    ${name}    Set Variable    Step Red
    Set Log Level    INFO
    Run Keyword    ${name}

L38 Loop Item Kept After Set Log Level
    FOR    ${color}    IN    Red    Blue
        Set Log Level    INFO
        Run Keyword    Step ${color}
    END

K39 Name Kept After Get Variable Value
    ${name}    Set Variable    Step Red
    ${v}    Get Variable Value    ${name}
    Run Keyword    ${name}

L39 Loop Item Kept After Get Variable Value
    FOR    ${color}    IN    Red    Blue
        ${v}    Get Variable Value    ${name}
        Run Keyword    Step ${color}
    END

K40 Name Kept After Run Keyword Unless
    ${name}    Set Variable    Step Red
    Run Keyword Unless    ${True}    Log    a
    Run Keyword    ${name}

L40 Loop Item Kept After Run Keyword Unless
    FOR    ${color}    IN    Red    Blue
        Run Keyword Unless    ${True}    Log    a
        Run Keyword    Step ${color}
    END

K41 Name Kept After Create List
    ${name}    Set Variable    Step Red
    ${v}    Create List    a    b
    Run Keyword    ${name}

L41 Loop Item Kept After Create List
    FOR    ${color}    IN    Red    Blue
        ${v}    Create List    a    b
        Run Keyword    Step ${color}
    END

K42 Name Kept After Append To List
    ${name}    Set Variable    Step Red
    Append To List    ${LIST}    a
    Run Keyword    ${name}

L42 Loop Item Kept After Append To List
    FOR    ${color}    IN    Red    Blue
        Append To List    ${LIST}    a
        Run Keyword    Step ${color}
    END

K43 Name Kept After Dictionary Should Contain Key
    ${name}    Set Variable    Step Red
    Dictionary Should Contain Key    ${DICT}    k
    Run Keyword    ${name}

L43 Loop Item Kept After Dictionary Should Contain Key
    FOR    ${color}    IN    Red    Blue
        Dictionary Should Contain Key    ${DICT}    k
        Run Keyword    Step ${color}
    END

K44 Name Kept After Get From List
    ${name}    Set Variable    Step Red
    ${v}    Get From List    ${LIST}    0
    Run Keyword    ${name}

L44 Loop Item Kept After Get From List
    FOR    ${color}    IN    Red    Blue
        ${v}    Get From List    ${LIST}    0
        Run Keyword    Step ${color}
    END

K45 Name Kept After List Should Contain Value
    ${name}    Set Variable    Step Red
    List Should Contain Value    ${LIST}    x
    Run Keyword    ${name}

L45 Loop Item Kept After List Should Contain Value
    FOR    ${color}    IN    Red    Blue
        List Should Contain Value    ${LIST}    x
        Run Keyword    Step ${color}
    END

K46 Name Kept After Sort List
    ${name}    Set Variable    Step Red
    Sort List    ${LIST}
    Run Keyword    ${name}

L46 Loop Item Kept After Sort List
    FOR    ${color}    IN    Red    Blue
        Sort List    ${LIST}
        Run Keyword    Step ${color}
    END

K47 Name Kept After Copy List
    ${name}    Set Variable    Step Red
    ${v}    Copy List    ${LIST}
    Run Keyword    ${name}

L47 Loop Item Kept After Copy List
    FOR    ${color}    IN    Red    Blue
        ${v}    Copy List    ${LIST}
        Run Keyword    Step ${color}
    END

K48 Name Kept After Copy Dictionary
    ${name}    Set Variable    Step Red
    ${v}    Copy Dictionary    ${DICT}
    Run Keyword    ${name}

L48 Loop Item Kept After Copy Dictionary
    FOR    ${color}    IN    Red    Blue
        ${v}    Copy Dictionary    ${DICT}
        Run Keyword    Step ${color}
    END

K49 Name Kept After Get Dictionary Values
    ${name}    Set Variable    Step Red
    ${v}    Get Dictionary Values    ${DICT}
    Run Keyword    ${name}

L49 Loop Item Kept After Get Dictionary Values
    FOR    ${color}    IN    Red    Blue
        ${v}    Get Dictionary Values    ${DICT}
        Run Keyword    Step ${color}
    END

K50 Name Kept After Combine Lists
    ${name}    Set Variable    Step Red
    ${v}    Combine Lists    ${LIST}    ${LIST}
    Run Keyword    ${name}

L50 Loop Item Kept After Combine Lists
    FOR    ${color}    IN    Red    Blue
        ${v}    Combine Lists    ${LIST}    ${LIST}
        Run Keyword    Step ${color}
    END

K51 Name Kept After Remove Values From List
    ${name}    Set Variable    Step Red
    Remove Values From List    ${LIST}    zz
    Run Keyword    ${name}

L51 Loop Item Kept After Remove Values From List
    FOR    ${color}    IN    Red    Blue
        Remove Values From List    ${LIST}    zz
        Run Keyword    Step ${color}
    END

K52 Name Kept After Set To Dictionary
    ${name}    Set Variable    Step Red
    Set To Dictionary    ${DICT}    k2=v2
    Run Keyword    ${name}

L52 Loop Item Kept After Set To Dictionary
    FOR    ${color}    IN    Red    Blue
        Set To Dictionary    ${DICT}    k2=v2
        Run Keyword    Step ${color}
    END

K53 Name Kept After Convert To Upper Case
    ${name}    Set Variable    Step Red
    ${v}    Convert To Upper Case    abc
    Run Keyword    ${name}

L53 Loop Item Kept After Convert To Upper Case
    FOR    ${color}    IN    Red    Blue
        ${v}    Convert To Upper Case    abc
        Run Keyword    Step ${color}
    END

K54 Name Kept After Split String
    ${name}    Set Variable    Step Red
    ${v}    Split String    a b
    Run Keyword    ${name}

L54 Loop Item Kept After Split String
    FOR    ${color}    IN    Red    Blue
        ${v}    Split String    a b
        Run Keyword    Step ${color}
    END

K55 Name Kept After Replace String
    ${name}    Set Variable    Step Red
    ${v}    Replace String    abc    a    b
    Run Keyword    ${name}

L55 Loop Item Kept After Replace String
    FOR    ${color}    IN    Red    Blue
        ${v}    Replace String    abc    a    b
        Run Keyword    Step ${color}
    END

K56 Name Kept After Get Substring
    ${name}    Set Variable    Step Red
    ${v}    Get Substring    abc    1
    Run Keyword    ${name}

L56 Loop Item Kept After Get Substring
    FOR    ${color}    IN    Red    Blue
        ${v}    Get Substring    abc    1
        Run Keyword    Step ${color}
    END

K57 Name Kept After Should Be String
    ${name}    Set Variable    Step Red
    Should Be String    abc
    Run Keyword    ${name}

L57 Loop Item Kept After Should Be String
    FOR    ${color}    IN    Red    Blue
        Should Be String    abc
        Run Keyword    Step ${color}
    END

K58 Name Kept After Fetch From Left
    ${name}    Set Variable    Step Red
    ${v}    Fetch From Left    a-b    -
    Run Keyword    ${name}

L58 Loop Item Kept After Fetch From Left
    FOR    ${color}    IN    Red    Blue
        ${v}    Fetch From Left    a-b    -
        Run Keyword    Step ${color}
    END

K59 Name Kept After Strip String
    ${name}    Set Variable    Step Red
    ${v}    Strip String    ${SPACE}a
    Run Keyword    ${name}

L59 Loop Item Kept After Strip String
    FOR    ${color}    IN    Red    Blue
        ${v}    Strip String    ${SPACE}a
        Run Keyword    Step ${color}
    END

K60 Name Kept After Get Regexp Matches
    ${name}    Set Variable    Step Red
    ${v}    Get Regexp Matches    abc    b
    Run Keyword    ${name}

L60 Loop Item Kept After Get Regexp Matches
    FOR    ${color}    IN    Red    Blue
        ${v}    Get Regexp Matches    abc    b
        Run Keyword    Step ${color}
    END

K61 Name Kept After Format String
    ${name}    Set Variable    Step Red
    ${v}    Format String    {}x    a
    Run Keyword    ${name}

L61 Loop Item Kept After Format String
    FOR    ${color}    IN    Red    Blue
        ${v}    Format String    {}x    a
        Run Keyword    Step ${color}
    END

K62 Name Kept After File Should Not Exist
    ${name}    Set Variable    Step Red
    File Should Not Exist    ${TEMPDIR}/r13_absent.txt
    Run Keyword    ${name}

L62 Loop Item Kept After File Should Not Exist
    FOR    ${color}    IN    Red    Blue
        File Should Not Exist    ${TEMPDIR}/r13_absent.txt
        Run Keyword    Step ${color}
    END

K63 Name Kept After Directory Should Exist
    ${name}    Set Variable    Step Red
    Directory Should Exist    ${CURDIR}
    Run Keyword    ${name}

L63 Loop Item Kept After Directory Should Exist
    FOR    ${color}    IN    Red    Blue
        Directory Should Exist    ${CURDIR}
        Run Keyword    Step ${color}
    END

K64 Name Kept After Join Path
    ${name}    Set Variable    Step Red
    ${v}    Join Path    a    b
    Run Keyword    ${name}

L64 Loop Item Kept After Join Path
    FOR    ${color}    IN    Red    Blue
        ${v}    Join Path    a    b
        Run Keyword    Step ${color}
    END

K65 Name Kept After Normalize Path
    ${name}    Set Variable    Step Red
    ${v}    Normalize Path    a/../b
    Run Keyword    ${name}

L65 Loop Item Kept After Normalize Path
    FOR    ${color}    IN    Red    Blue
        ${v}    Normalize Path    a/../b
        Run Keyword    Step ${color}
    END

K66 Name Kept After List Directory
    ${name}    Set Variable    Step Red
    ${v}    List Directory    ${CURDIR}
    Run Keyword    ${name}

L66 Loop Item Kept After List Directory
    FOR    ${color}    IN    Red    Blue
        ${v}    List Directory    ${CURDIR}
        Run Keyword    Step ${color}
    END

K67 Name Kept After Set Environment Variable
    ${name}    Set Variable    Step Red
    Set Environment Variable    R13_SET    1
    Run Keyword    ${name}

L67 Loop Item Kept After Set Environment Variable
    FOR    ${color}    IN    Red    Blue
        Set Environment Variable    R13_SET    1
        Run Keyword    Step ${color}
    END

K68 Name Kept After Get Current Date
    ${name}    Set Variable    Step Red
    ${v}    Get Current Date
    Run Keyword    ${name}

L68 Loop Item Kept After Get Current Date
    FOR    ${color}    IN    Red    Blue
        ${v}    Get Current Date
        Run Keyword    Step ${color}
    END

K69 Name Kept After Add Time To Date
    ${name}    Set Variable    Step Red
    ${v}    Add Time To Date    2020-01-01    1 day
    Run Keyword    ${name}

L69 Loop Item Kept After Add Time To Date
    FOR    ${color}    IN    Red    Blue
        ${v}    Add Time To Date    2020-01-01    1 day
        Run Keyword    Step ${color}
    END

K70 Name Kept After Convert Date
    ${name}    Set Variable    Step Red
    ${v}    Convert Date    2020-01-01
    Run Keyword    ${name}

L70 Loop Item Kept After Convert Date
    FOR    ${color}    IN    Red    Blue
        ${v}    Convert Date    2020-01-01
        Run Keyword    Step ${color}
    END

K71 Name Kept After Stub Action
    ${name}    Set Variable    Step Red
    Stub Action    a
    Run Keyword    ${name}

L71 Loop Item Kept After Stub Action
    FOR    ${color}    IN    Red    Blue
        Stub Action    a
        Run Keyword    Step ${color}
    END

K72 Name Kept After Stub Text
    ${name}    Set Variable    Step Red
    ${v}    Stub Text
    Run Keyword    ${name}

L72 Loop Item Kept After Stub Text
    FOR    ${color}    IN    Red    Blue
        ${v}    Stub Text
        Run Keyword    Step ${color}
    END

K73 Name Kept After Stub Parts
    ${name}    Set Variable    Step Red
    ${v}    Stub Parts
    Run Keyword    ${name}

L73 Loop Item Kept After Stub Parts
    FOR    ${color}    IN    Red    Blue
        ${v}    Stub Parts
        Run Keyword    Step ${color}
    END

*** Keywords ***
Step Red
    [Arguments]    @{a}    &{k}
    No Operation

Step Blue
    [Arguments]    @{a}    &{k}
    No Operation
