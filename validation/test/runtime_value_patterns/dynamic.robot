*** Settings ***
Library    Collections
Library    String
Library    OperatingSystem
*** Test Cases ***
Binary Hex Decode
    ${target}    Evaluate    bytes.fromhex('41637475616c204b6579776f7264').decode()
    Run Keyword    ${target}
Python Deque Pop
    ${target}    Evaluate    __import__('collections').deque(['Actual Keyword']).pop()
    Run Keyword    ${target}
Python Unicode Normalize
    ${target}    Evaluate    __import__('unicodedata').normalize('NFC', 'Actual Keyword')
    Run Keyword    ${target}
Python Matrix Comprehension
    ${target}    Evaluate    [v for row in [['Actual Keyword']] for v in row][0]
    Run Keyword    ${target}
Python Operator Getter
    ${target}    Evaluate    __import__('operator').itemgetter('target')({'target': 'Actual Keyword'})
    Run Keyword    ${target}
Python JSON Object Hook
    ${target}    Evaluate    __import__('json').loads('{"name":"Actual Keyword"}').get('name')
    Run Keyword    ${target}
Call Method Setdefault
    &{values}    Create Dictionary
    ${target}    Call Method    ${values}    setdefault    target    Actual Keyword
    Run Keyword    ${target}
Call Method List Copy
    @{values}    Create List    Actual Keyword
    ${copy}    Call Method    ${values}    copy
    Run Keyword    ${copy}[0]
Collection Filter Dictionary
    &{values}    Create Dictionary    target=Actual Keyword    other=Wrong Keyword
    ${chosen}    Keep In Dictionary    ${values}    target
    Run Keyword    ${values}[target]
Python Regex Substitute
    ${target}    Evaluate    __import__('re').sub('_', ' ', 'Actual_Keyword')
    Run Keyword    ${target}
Call Method Dict Get
    &{values}    Create Dictionary    target=Actual Keyword
    ${target}    Call Method    ${values}    get    target
    Run Keyword    ${target}
Python Str Removeprefix
    ${target}    Evaluate    'prefixActual Keyword'.removeprefix('prefix')
    Run Keyword    ${target}
*** Keywords ***
Actual Keyword
    No Operation
Wrong Keyword
    Fail    Wrong target.
